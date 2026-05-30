package com.flexikanban.userservice.kafka;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;

import static com.flexikanban.userservice.config.KafkaConfig.KAFKA_PUBLISHER_EXECUTOR_BEAN_NAME;

/**
 * Компонент для отправки сообщений в Kafka.
 *
 * <p>Назначение:
 * инкапсулирует логику отправки сообщений в Kafka с поддержкой:
 * <ul>
 *   <li>транзакционной отправки</li>
 *   <li>обработки ошибок</li>
 *   <li>колбэков onSuccess / onFailure</li>
 *   <li>метрик по успехам, ошибкам и задержкам</li>
 * </ul>
 * </p>
 *
 * <p>Используется как инфраструктурный слой между бизнес-логикой
 * и брокером сообщений Kafka.</p>
 *
 * <p>Важно:
 * publish теперь запускается асинхронно на выделенном executor-е,
 * но внутри worker thread всё ещё ждёт broker ack перед success-callback.
 * Это позволяет не блокировать планировщик outbox,
 * не переводя запись в {@code SENT} раньше завершения Kafka transaction.</p>
 */
@Slf4j
@Component
public class KafkaPublisher {

    /**
     * Имя метрики количества попыток publish.
     */
    private static final String PUBLISH_COUNTER_METRIC = "flexikanban_user_service_kafka_publish_total";

    /**
     * Имя метрики длительности publish.
     */
    private static final String PUBLISH_LATENCY_METRIC = "flexikanban_user_service_kafka_publish_latency";

    /**
     * Общее имя тега для результата операции.
     */
    private static final String RESULT_TAG = "result";

    /**
     * Spring KafkaTemplate для отправки сообщений.
     *
     * <p>Настроен через KafkaConfig:
     * <ul>
     *   <li>сериализация key/value</li>
     *   <li>transactional producer</li>
     * </ul>
     * </p>
     */
    private final KafkaTemplate<String, byte[]> kafkaTemplate;

    /**
     * Реестр метрик Micrometer.
     */
    private final MeterRegistry meterRegistry;

    /**
     * Выделенный executor для publish-задач.
     */
    private final Executor publishExecutor;

    /**
     * Максимальное время ожидания broker ack для одной отправки.
     */
    private final long sendTimeoutMs;

    public KafkaPublisher(
            KafkaTemplate<String, byte[]> kafkaTemplate,
            MeterRegistry meterRegistry,
            @Qualifier(KAFKA_PUBLISHER_EXECUTOR_BEAN_NAME) Executor publishExecutor,
            @Value("${app.kafka.publisher.send-timeout-ms:10000}") long sendTimeoutMs
    ) {
        this.kafkaTemplate = kafkaTemplate;
        this.meterRegistry = meterRegistry;
        this.publishExecutor = publishExecutor;
        if (sendTimeoutMs <= 0) {
            throw new IllegalStateException("app.kafka.publisher.send-timeout-ms должен быть больше 0");
        }
        this.sendTimeoutMs = sendTimeoutMs;
    }

    /**
     * Отправляет сообщение в Kafka асинхронно.
     *
     * <p>Алгоритм:
     * <ol>
     *   <li>нормализует и валидирует topic</li>
     *   <li>ставит publish-задачу в выделенный executor</li>
     *   <li>внутри worker thread выполняет транзакционную отправку в Kafka</li>
     *   <li>ждёт broker ack с таймаутом и завершения producer transaction</li>
     *   <li>только после этого вызывает onSuccess либо onFailure</li>
     *   <li>всегда пишет метрики результата и длительности в worker thread</li>
     * </ol>
     * </p>
     *
     * @param topic Kafka topic
     * @param key ключ сообщения (используется для partitioning)
     * @param payload тело сообщения (байтовый массив)
     * @param onSuccess вызывается при успешной отправке
     * @param onFailure вызывается при ошибке и получает Throwable с причиной
     */
    public CompletableFuture<Void> sendAsync(
            String topic,
            String key,
            byte[] payload,
            Runnable onSuccess,
            Consumer<Throwable> onFailure
    ) {
        long startedAtNanos = System.nanoTime();
        CompletableFuture<Void> publishResult = new CompletableFuture<>();

        final String normalizedTopic;
        try {
            normalizedTopic = normalizeTopic(topic);
        } catch (Exception ex) {
            handlePublishFailure(topic, key, payload, onFailure, startedAtNanos, publishResult, ex);
            return publishResult;
        }

        try {
            publishExecutor.execute(() -> doSend(
                    normalizedTopic,
                    key,
                    payload,
                    onSuccess,
                    onFailure,
                    startedAtNanos,
                    publishResult
            ));
        } catch (RejectedExecutionException ex) {
            handlePublishFailure(normalizedTopic, key, payload, onFailure, startedAtNanos, publishResult, ex);
        }

        return publishResult;
    }

    private void doSend(
            String topic,
            String key,
            byte[] payload,
            Runnable onSuccess,
            Consumer<Throwable> onFailure,
            long startedAtNanos,
            CompletableFuture<Void> publishResult
    ) {
        String result = "failure";

        try {
            kafkaTemplate.executeInTransaction(operations -> {
                try {
                    // Даже при async API ждём broker ack внутри worker thread,
                    // чтобы success-callback запускался только после завершения Kafka transaction.
                    operations.send(topic, key, payload).get(sendTimeoutMs, TimeUnit.MILLISECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Kafka send interrupted", e);
                } catch (ExecutionException | TimeoutException e) {
                    throw new IllegalStateException("Kafka send failed", e);
                }

                return null;
            });

            log.info(
                    "Kafka sent: topic={} key={} payloadBytes={} timeoutMs={}",
                    topic,
                    key,
                    payloadLength(payload),
                    sendTimeoutMs
            );

            runSuccessCallback(onSuccess);
            result = "success";
            publishResult.complete(null);
        } catch (Exception ex) {
            handlePublishFailure(topic, key, payload, onFailure, startedAtNanos, publishResult, ex);
            return;
        } finally {
            if (!publishResult.isCompletedExceptionally()) {
                recordMetrics(result, startedAtNanos);
            }
        }
    }

    private void handlePublishFailure(
            String topic,
            String key,
            byte[] payload,
            Consumer<Throwable> onFailure,
            long startedAtNanos,
            CompletableFuture<Void> publishResult,
            Exception ex
    ) {
        log.error(
                "Kafka send failed: topic={} key={} payloadBytes={} timeoutMs={} error={}",
                topic,
                key,
                payloadLength(payload),
                sendTimeoutMs,
                ex.getMessage(),
                ex
        );

        runFailureCallback(onFailure, ex, topic, key);
        recordMetrics("failure", startedAtNanos);
        publishResult.completeExceptionally(ex);
    }

    /**
     * Выполняет success-callback только если он действительно передан.
     */
    private void runSuccessCallback(Runnable onSuccess) {
        if (onSuccess != null) {
            onSuccess.run();
        }
    }

    /**
     * Выполняет failure-callback и не даёт ошибке callback-а скрыть исходную причину publish.
     */
    private void runFailureCallback(Consumer<Throwable> onFailure, Throwable failure, String topic, String key) {
        if (onFailure == null) {
            return;
        }

        try {
            onFailure.accept(failure);
        } catch (Exception callbackException) {
            log.error(
                    "Kafka failure callback failed: topic={} key={} callbackError={}",
                    topic,
                    key,
                    callbackException.getMessage(),
                    callbackException
            );
        }
    }

    /**
     * Валидирует topic из вызывающего кода.
     */
    private String normalizeTopic(String topic) {
        String normalizedTopic = topic == null ? "" : topic.trim();
        if (normalizedTopic.isBlank()) {
            throw new IllegalArgumentException("Kafka topic не должен быть пустым");
        }
        return normalizedTopic;
    }

    /**
     * Возвращает длину payload для логов и метрик.
     */
    private int payloadLength(byte[] payload) {
        return payload == null ? 0 : payload.length;
    }

    /**
     * Пишет счётчик и длительность publish в Micrometer.
     */
    private void recordMetrics(String result, long startedAtNanos) {
        meterRegistry.counter(PUBLISH_COUNTER_METRIC, RESULT_TAG, result).increment();

        Timer.builder(PUBLISH_LATENCY_METRIC)
                .description("Latency of asynchronous Kafka publish worker attempts in user-service")
                .tag(RESULT_TAG, result)
                .register(meterRegistry)
                .record(Duration.ofNanos(System.nanoTime() - startedAtNanos));
    }
}
