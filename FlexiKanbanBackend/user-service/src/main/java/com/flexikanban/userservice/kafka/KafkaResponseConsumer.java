package com.flexikanban.userservice.kafka;

import com.flexikanban.userservice.config.KafkaConfig;
import com.flexikanban.userservice.outbox.OutboxEvent;
import com.flexikanban.userservice.outbox.OutboxRepository;
import com.flexikanban.userservice.outbox.OutboxStatus;
import com.flexikanban.userservice.proto.Ack;
import com.flexikanban.userservice.proto.AckStatus;
import com.google.protobuf.InvalidProtocolBufferException;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

/**
 * Kafka consumer для обработки ответных сообщений (acknowledgement),
 * приходящих после обработки ранее отправленных событий.
 *
 * <p>Назначение:
 * этот компонент завершает цикл outbox-публикации:
 * <ul>
 *   <li>сервис ранее отправляет событие во внешний мир</li>
 *   <li>другая сторона обрабатывает его</li>
 *   <li>после обработки присылает ack-ответ</li>
 *   <li>данный consumer обновляет состояние outbox-события</li>
 * </ul>
 * </p>
 *
 * <p>Основные сценарии:
 * <ul>
 *   <li>если ack сообщает об успехе — событие удаляется из outbox</li>
 *   <li>если ack сообщает о неуспехе — событие переводится в FAILED без скрытого rollback бизнес-данных</li>
 *   <li>битые ack-сообщения подтверждаются и пропускаются, чтобы не зациклить consumer</li>
 * </ul>
 * </p>
 *
 * <p>Важно:
 * компонент работает в manual ack режиме Kafka listener-а.
 * Это означает, что подтверждение offset-а выполняется вручную
 * только после успешной обработки сообщения или после принятого решения
 * о том, что сообщение нужно пропустить.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class KafkaResponseConsumer {

    /**
     * Имя счётчика результатов обработки ack.
     */
    private static final String ACK_COUNTER_METRIC = "flexikanban_user_service_kafka_ack_total";

    /**
     * Имя метрики длительности обработки ack.
     */
    private static final String ACK_LATENCY_METRIC = "flexikanban_user_service_kafka_ack_latency";

    /**
     * Общее имя тега результата.
     */
    private static final String RESULT_TAG = "result";

    /**
     * Репозиторий outbox-событий.
     *
     * <p>Используется для:
     * <ul>
     *   <li>поиска исходного outbox-события по eventId из ack</li>
     *   <li>удаления успешно обработанного события</li>
     *   <li>сохранения события в новом статусе при ошибке</li>
     * </ul>
     * </p>
     */
    private final OutboxRepository outboxRepository;

    /**
     * Реестр метрик Micrometer.
     */
    private final MeterRegistry meterRegistry;

    /**
     * Обрабатывает входящее ack-сообщение из Kafka.
     *
     * <p>Источник:
     * topic ответа на user-sync / outbox-публикацию.</p>
     *
     * <p>Алгоритм работы:
     * <ol>
     *   <li>парсит protobuf Ack из входного массива байт</li>
     *   <li>валидирует enum-статус и отдельно валидирует eventId</li>
     *   <li>ищет соответствующее outbox-событие в БД</li>
     *   <li>если ack = SUCCESS — удаляет событие из outbox</li>
     *   <li>если ack = FAILED — переводит событие в FAILED и фиксирует инцидент доставки</li>
     *   <li>в явном виде подтверждает Kafka offset</li>
     * </ol>
     * </p>
     *
     * <p>Особенности обработки ошибок:
     * <ul>
     *   <li>некорректный protobuf payload считается безнадёжно плохим — запись логируется и подтверждается</li>
     *   <li>битый eventId или неизвестный status тоже считаются безнадёжно плохими и подтверждаются</li>
     *   <li>прочие ошибки не подтверждаются — Kafka сможет переотправить запись</li>
     * </ul>
     * </p>
     *
     * @param message бинарное Kafka-сообщение с protobuf Ack
     * @param acknowledgment объект ручного подтверждения Kafka offset
     */
    @KafkaListener(
            topics = "${app.kafka.topics.user-sync-response:user-sync-response-topic}",
            groupId = "${spring.kafka.consumer.group-id:user-service}",
            // Используем имя factory из общей константы,
            // чтобы не дублировать строку вручную в аннотации и конфиге.
            containerFactory = KafkaConfig.DEFAULT_KAFKA_LISTENER_CONTAINER_FACTORY_BEAN_NAME
    )
    public void handleResponse(byte[] message, Acknowledgment acknowledgment) {
        long startedAtNanos = System.nanoTime();
        String result = "retryable_error";

        try {
            // Парсим protobuf ack-сообщение из входного набора байт.
            Ack ackMessage = Ack.parseFrom(message);

            AckStatus ackStatus = ackMessage.getStatus();
            if (ackStatus == AckStatus.ACK_STATUS_UNSPECIFIED || ackStatus == AckStatus.UNRECOGNIZED) {
                log.error("Invalid ack status '{}', skipping record", ackMessage.getStatus());
                acknowledgment.acknowledge();
                result = "invalid_status";
                return;
            }

            // Отдельно валидируем eventId, чтобы битые сообщения не зацикливали consumer.
            Long eventId = parseEventId(ackMessage.getEventId());
            if (eventId == null) {
                log.error("Invalid ack eventId '{}', skipping record", ackMessage.getEventId());
                acknowledgment.acknowledge();
                result = "invalid_event_id";
                return;
            }

            // Ищем исходное outbox-событие в базе данных.
            Optional<OutboxEvent> eventOpt = outboxRepository.findById(eventId);

            // Если событие не найдено, это может означать:
            // - событие уже было удалено ранее
            // - пришёл дублирующий ack
            // - eventId больше не существует в локальной таблице
            // В этом случае запись считаем обработанной и подтверждаем offset.
            if (eventOpt.isEmpty()) {
                log.warn("Outbox event {} not found for ack", eventId);
                acknowledgment.acknowledge();
                result = "missing_event";
                return;
            }

            OutboxEvent event = eventOpt.get();
            result = handleAck(eventId, event, ackStatus);

            // Подтверждаем Kafka offset только после завершения всей логики обработки.
            acknowledgment.acknowledge();
        } catch (InvalidProtocolBufferException e) {
            // Если payload не удаётся распарсить как protobuf Ack,
            // повторная доставка, скорее всего, не поможет.
            log.error("Invalid ack payload, skipping record", e);
            acknowledgment.acknowledge();
            result = "invalid_payload";
        } catch (Exception e) {
            // Любая другая ошибка считается потенциально временной или исправимой.
            // Offset НЕ подтверждаем — запись сможет быть прочитана повторно.
            log.error("Failed to handle response, record will be retried", e);
        } finally {
            recordMetrics(result, startedAtNanos);
        }
    }

    /**
     * Применяет итоговую бизнес-логику к найденному outbox-событию.
     */
    private String handleAck(Long eventId, OutboxEvent event, AckStatus ackStatus) {
        return switch (ackStatus) {
            case ACK_STATUS_SUCCESS -> handleSuccessAck(eventId, event);
            case ACK_STATUS_FAILED -> handleFailedAck(eventId, event);
            case ACK_STATUS_UNSPECIFIED, UNRECOGNIZED -> throw new IllegalStateException("Ack status must be validated earlier");
        };
    }

    /**
     * Обрабатывает успешный downstream ack.
     *
     * <p>Если событие уже было помечено как FAILED,
     * поздний SUCCESS не затирает инцидент и не удаляет запись.</p>
     */
    private String handleSuccessAck(Long eventId, OutboxEvent event) {
        if (event.getStatus() == OutboxStatus.FAILED) {
            log.warn("Late SUCCESS ack ignored for already failed event {}", eventId);
            return "late_success_ignored";
        }

        if (event.getStatus() != OutboxStatus.SENT) {
            log.warn(
                    "SUCCESS ack ignored for event {} because current status is {} instead of SENT",
                    eventId,
                    event.getStatus()
            );
            return "unexpected_success_status";
        }

        int deletedRows = outboxRepository.deleteByIdAndStatus(eventId, OutboxStatus.SENT);
        if (deletedRows == 0) {
            log.warn("SUCCESS ack could not remove event {} because status changed concurrently", eventId);
            return "success_conflict";
        }

        log.info("Event {} processed successfully, removed from outbox", eventId);
        return "success";
    }

    /**
     * Обрабатывает неуспешный downstream ack.
     *
     * <p>Автоматическую компенсацию здесь больше не запускаем:
     * downstream failure не должен молча откатывать локальную бизнес-операцию
     * по неполному snapshot. Дублирующий FAILED ack игнорируем,
     * чтобы не дублировать инцидентный шум.</p>
     */
    private String handleFailedAck(Long eventId, OutboxEvent event) {
        if (event.getStatus() == OutboxStatus.FAILED) {
            log.warn("Duplicate FAILED ack ignored for already failed event {}", eventId);
            return "duplicate_failed_ignored";
        }

        if (event.getStatus() != OutboxStatus.SENT) {
            log.warn(
                    "FAILED ack ignored for event {} because current status is {} instead of SENT",
                    eventId,
                    event.getStatus()
            );
            return "unexpected_failed_status";
        }

        int updatedRows = outboxRepository.markAsFailedIfCurrent(
                eventId,
                OutboxStatus.SENT,
                OutboxStatus.FAILED,
                Instant.now()
        );
        if (updatedRows == 0) {
            log.warn("FAILED ack could not mark event {} because status changed concurrently", eventId);
            return "failed_conflict";
        }

        event.setStatus(OutboxStatus.FAILED);
        event.setRetries(event.getRetries() + 1);

        log.warn(
                "Event {} failed downstream processing and was marked as FAILED for manual/retry handling, retries={}",
                eventId,
                event.getRetries()
        );
        return "failed";
    }

    /**
     * Преобразует строковый eventId из protobuf в Long.
     *
     * <p>Возвращаем null, а не бросаем исключение наружу,
     * чтобы явно отделить невосстановимо плохой payload от временных ошибок инфраструктуры.</p>
     */
    private Long parseEventId(String rawEventId) {
        String normalizedEventId = rawEventId == null ? "" : rawEventId.trim();
        if (normalizedEventId.isBlank()) {
            return null;
        }

        try {
            return Long.valueOf(normalizedEventId);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    /**
     * Пишет счётчик и длительность обработки ack в Micrometer.
     */
    private void recordMetrics(String result, long startedAtNanos) {
        meterRegistry.counter(ACK_COUNTER_METRIC, RESULT_TAG, result).increment();

        Timer.builder(ACK_LATENCY_METRIC)
                .description("Latency of Kafka ack handling in user-service")
                .tag(RESULT_TAG, result)
                .register(meterRegistry)
                .record(Duration.ofNanos(System.nanoTime() - startedAtNanos));
    }

}
