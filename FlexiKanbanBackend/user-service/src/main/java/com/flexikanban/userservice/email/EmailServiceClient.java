package com.flexikanban.userservice.email;

import com.flexikanban.userservice.proto.EmailPayload2;
import com.flexikanban.userservice.proto.EmailServiceGrpc;
import com.flexikanban.userservice.proto.SendEmailResponse;
import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import io.grpc.StatusRuntimeException;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

/**
 * Клиент для взаимодействия с email-service через gRPC.
 *
 * <p>Назначение:</p>
 * <ul>
 *   <li>строит и хранит gRPC-канал до email-service;</li>
 *   <li>отправляет письма через blocking stub с явным deadline;</li>
 *   <li>пишет в логи только технические признаки запроса без утечки темы и HTML-тела;</li>
 *   <li>аккуратно закрывает канал при остановке приложения.</li>
 * </ul>
 */
@Slf4j
@Component
public class EmailServiceClient {

    /**
     * Сколько секунд ждём штатное закрытие канала перед принудительным shutdown.
     */
    private static final long SHUTDOWN_WAIT_SECONDS = 5L;

    /**
     * Реальный gRPC-канал до email-service.
     *
     * <p>Храним его как поле, чтобы можно было корректно закрыть соединение при shutdown приложения.</p>
     */
    private final ManagedChannel channel;

    /**
     * Blocking stub для синхронного RPC-вызова sendEmail.
     */
    private final EmailServiceGrpc.EmailServiceBlockingStub blockingStub;

    /**
     * Строка с адресом назначения для логов и диагностики.
     */
    private final String targetDescription;

    /**
     * Максимальное время ожидания одного gRPC-вызова в миллисекундах.
     */
    private final long rpcTimeoutMs;

    /**
     * Создает клиент email-service и подготавливает gRPC-канал.
     *
     * @param host хост email-service
     * @param port порт email-service
     * @param usePlaintext нужно ли использовать plaintext transport
     * @param rpcTimeoutMs deadline одного RPC-вызова в миллисекундах
     */
    public EmailServiceClient(
            @Value("${email.service.host:localhost}") String host,
            @Value("${email.service.port:9091}") int port,
            @Value("${email.service.use-plaintext:true}") boolean usePlaintext,
            @Value("${email.service.rpc-timeout-ms:5000}") long rpcTimeoutMs) {

        // Сначала валидируем и нормализуем входную конфигурацию,
        // чтобы приложение падало на старте, а не в момент первой отправки письма.
        String normalizedHost = normalizeHost(host);
        int validatedPort = validatePort(port);
        long validatedRpcTimeoutMs = validateRpcTimeoutMs(rpcTimeoutMs);

        this.targetDescription = normalizedHost + ':' + validatedPort;
        this.rpcTimeoutMs = validatedRpcTimeoutMs;

        // Создаем builder канала ровно один раз и дальше явно выбираем транспорт.
        ManagedChannelBuilder<?> channelBuilder = ManagedChannelBuilder.forAddress(normalizedHost, validatedPort);
        if (usePlaintext) {
            channelBuilder.usePlaintext();
        } else {
            // Когда обе стороны готовы к защищенному транспорту,
            // этот режим включает стандартный TLS для gRPC-канала.
            channelBuilder.useTransportSecurity();
        }

        this.channel = channelBuilder.build();
        this.blockingStub = EmailServiceGrpc.newBlockingStub(channel);

        log.info(
                "Email gRPC client initialized: target={} plaintext={} timeoutMs={}",
                targetDescription,
                usePlaintext,
                validatedRpcTimeoutMs
        );
    }

    /**
     * Отправляет письмо через gRPC email-service.
     *
     * <p>Метод:</p>
     * <ol>
     *   <li>проверяет обязательные входные данные;</li>
     *   <li>формирует protobuf payload;</li>
     *   <li>отправляет RPC-вызов с deadline;</li>
     *   <li>проверяет application-level ответ {@code success};</li>
     *   <li>при транспортном или бизнес-сбое бросает {@link EmailDeliveryException}.</li>
     * </ol>
     *
     * @param to email получателя
     * @param subject тема письма
     * @param htmlBody HTML-тело письма
     */
    public void sendEmail(String to, String subject, String htmlBody) {

        // Нормализуем получателя и проверяем обязательные поля до сетевого вызова,
        // чтобы не гонять заведомо битый запрос в соседний сервис.
        String normalizedRecipient = normalizeRecipient(to);
        String safeSubject = requireText(subject, "Тема email обязательна");
        String safeHtmlBody = requireText(htmlBody, "HTML-тело email обязательно");

        // Формируем protobuf-сообщение с уже проверенными значениями.
        EmailPayload2 payload = EmailPayload2.newBuilder()
                .setTo(normalizedRecipient)
                .setSubject(safeSubject)
                .setBody(safeHtmlBody)
                .build();

        try {
            // Навешиваем deadline на каждый вызов отдельно,
            // чтобы один зависший RPC не блокировал поток бесконечно.
            SendEmailResponse response = blockingStub
                    .withDeadlineAfter(rpcTimeoutMs, TimeUnit.MILLISECONDS)
                    .sendEmail(payload);

            // Важно смотреть не только на успех RPC как транспорта,
            // но и на флаг success из прикладного контракта сервиса.
            if (!response.getSuccess()) {
                log.warn(
                        "Email service rejected email request: target={} recipient={} subjectLength={} htmlLength={} remoteDetailsPresent={}",
                        targetDescription,
                        maskEmail(normalizedRecipient),
                        safeSubject.length(),
                        safeHtmlBody.length(),
                        hasRemoteDetails(response.getMessage())
                );
                throw new EmailDeliveryException("Email service rejected email request");
            }

            // В лог кладем только техническую диагностику,
            // не сохраняя тему и HTML письма целиком.
            log.info(
                    "Email forwarded to email-service: target={} recipient={} subjectLength={} htmlLength={}",
                    targetDescription,
                    maskEmail(normalizedRecipient),
                    safeSubject.length(),
                    safeHtmlBody.length()
            );
        } catch (StatusRuntimeException ex) {
            // gRPC-исключение переводим в отдельную доменную ошибку,
            // чтобы верхний слой отличал проблемы доставки от бизнес-конфликтов.
            log.error(
                    "Email gRPC call failed: target={} recipient={} status={}",
                    targetDescription,
                    maskEmail(normalizedRecipient),
                    ex.getStatus(),
                    ex
            );
            throw new EmailDeliveryException("Email service is unavailable", ex);
        }
    }

    /**
     * Корректно закрывает gRPC-канал при остановке приложения.
     */
    @PreDestroy
    public void shutdown() {
        // Если канал уже начали останавливать ранее,
        // повторно запускать процедуру не нужно.
        if (channel.isShutdown()) {
            return;
        }

        // Сначала даем каналу шанс закрыться штатно.
        channel.shutdown();
        try {
            if (!channel.awaitTermination(SHUTDOWN_WAIT_SECONDS, TimeUnit.SECONDS)) {
                log.warn("Email gRPC channel did not stop in time, forcing shutdown: target={}", targetDescription);
                channel.shutdownNow();
                if (!channel.awaitTermination(SHUTDOWN_WAIT_SECONDS, TimeUnit.SECONDS)) {
                    log.warn("Email gRPC channel still not terminated after force shutdown: target={}", targetDescription);
                }
            }
        } catch (InterruptedException ex) {
            // Возвращаем флаг прерывания в поток и добиваем канал принудительно,
            // чтобы shutdown не завис в неопределенном состоянии.
            Thread.currentThread().interrupt();
            log.warn("Email gRPC channel shutdown interrupted: target={}", targetDescription, ex);
            channel.shutdownNow();
        }
    }

    /**
     * Проверяет, что хост email-service не пустой.
     *
     * @param host исходное значение из конфигурации
     * @return нормализованный хост без внешних пробелов
     */
    private static String normalizeHost(String host) {
        String normalizedHost = requireText(host, "email.service.host must not be blank").trim();
        if (normalizedHost.contains(" ")) {
            throw new IllegalStateException("email.service.host must not contain spaces");
        }
        return normalizedHost;
    }

    /**
     * Проверяет, что порт попадает в стандартный TCP-диапазон.
     *
     * @param port порт из конфигурации
     * @return тот же порт, если он корректен
     */
    private static int validatePort(int port) {
        if (port < 1 || port > 65535) {
            throw new IllegalStateException("email.service.port must be in range 1..65535");
        }
        return port;
    }

    /**
     * Проверяет, что deadline gRPC-вызова задан положительным числом.
     *
     * @param rpcTimeoutMs timeout из конфигурации
     * @return тот же timeout, если он корректен
     */
    private static long validateRpcTimeoutMs(long rpcTimeoutMs) {
        if (rpcTimeoutMs <= 0) {
            throw new IllegalStateException("email.service.rpc-timeout-ms must be greater than zero");
        }
        return rpcTimeoutMs;
    }

    /**
     * Нормализует email получателя перед отправкой во внешний сервис.
     *
     * @param recipient исходный email получателя
     * @return email без внешних пробелов
     */
    private static String normalizeRecipient(String recipient) {
        return requireText(recipient, "Адрес получателя email обязателен").trim();
    }

    /**
     * Проверяет, что строка не null и не пустая.
     *
     * @param value исходное значение
     * @param errorMessage сообщение ошибки при невалидном значении
     * @return исходная строка, если она содержит полезные символы
     */
    private static String requireText(String value, String errorMessage) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(errorMessage);
        }
        return value;
    }

    /**
     * Возвращает признак, прислал ли удаленный сервис какие-либо детали ошибки.
     *
     * @param message сообщение из ответа email-service
     * @return {@code true}, если строка непустая
     */
    private static boolean hasRemoteDetails(String message) {
        return message != null && !message.isBlank();
    }

    /**
     * Маскирует email для логов, чтобы не хранить полный адрес получателя.
     *
     * @param email email получателя
     * @return безопасное представление адреса для логов
     */
    private static String maskEmail(String email) {
        int atIndex = email.indexOf('@');
        if (atIndex <= 1) {
            return "***";
        }
        return email.charAt(0) + "***" + email.substring(atIndex);
    }
}
