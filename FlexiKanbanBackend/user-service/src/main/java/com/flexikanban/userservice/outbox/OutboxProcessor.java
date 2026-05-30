package com.flexikanban.userservice.outbox;

import com.flexikanban.userservice.kafka.KafkaPublisher;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;

/**
 * Сервис-обработчик outbox-событий.
 *
 * <p>Назначение:
 * периодически читать из таблицы outbox события со статусом {@code PENDING},
 * пытаться отправить их в Kafka и обновлять статус обработки.</p>
 *
 * <p>Этот класс является частью реализации паттерна Outbox Pattern,
 * который нужен для более надёжной доставки событий из БД во внешнюю шину сообщений.</p>
 *
 * <p>Текущий алгоритм работы:
 * <ol>
 *   <li>по расписанию выбираются первые 10 событий со статусом {@code PENDING}</li>
 *   <li>для каждого события выполняется попытка "захвата" через переход {@code PENDING -> PROCESSING}</li>
 *   <li>событие отправляется в Kafka</li>
 *   <li>после broker ack событие переводится в {@code SENT}</li>
 *   <li>при ошибке событие переводится в {@code FAILED}, увеличивается счётчик retries</li>
 * </ol>
 * </p>
 */
@Service
@Slf4j
public class OutboxProcessor {

    /**
     * Репозиторий для чтения и обновления outbox-событий.
     *
     * <p>Используется для:
     * <ul>
     *   <li>получения новых событий на отправку</li>
     *   <li>сохранения промежуточного статуса</li>
     * </ul>
     * </p>
     */
    private final OutboxRepository outboxRepository;

    /**
     * Компонент отправки сообщений в Kafka.
     *
     * <p>Ожидается, что он умеет:
     * <ul>
     *   <li>отправлять payload в указанный topic</li>
     *   <li>вызывать callback при успехе</li>
     *   <li>вызывать callback при ошибке</li>
     * </ul>
     * </p>
     */
    private final KafkaPublisher kafkaPublisher;

    /**
     * Topic для публикации user-sync событий.
     *
     * <p>Вынесен в конфигурацию,
     * чтобы не держать строковый литерал прямо в коде.</p>
     */
    private final String userSyncTopic;

    /**
     * Размер одной пачки outbox-событий.
     *
     * <p>Значение вынесено в конфигурацию,
     * чтобы можно было управлять нагрузкой без перекомпиляции сервиса.</p>
     */
    private final int outboxBatchSize;

    public OutboxProcessor(
            OutboxRepository outboxRepository,
            KafkaPublisher kafkaPublisher,
            @Value("${app.kafka.topics.user-sync:user-sync-topic}") String userSyncTopic,
            @Value("${app.outbox.processor.batch-size:10}") int outboxBatchSize
    ) {
        this.outboxRepository = outboxRepository;
        this.kafkaPublisher = kafkaPublisher;
        this.userSyncTopic = normalizeUserSyncTopic(userSyncTopic);
        this.outboxBatchSize = normalizeOutboxBatchSize(outboxBatchSize);
    }

    /**
     * Периодическая обработка outbox-событий.
     *
     * <p>Запускается каждые 5 секунд после завершения предыдущего выполнения.</p>
     *
     * <p>Что делает метод:
     * <ul>
     *   <li>читает максимум 10 событий со статусом {@code PENDING}</li>
     *   <li>для каждого события пытается атомарно выполнить переход {@code PENDING -> PROCESSING}</li>
     *   <li>пытается отправить событие в Kafka</li>
     *   <li>при broker ack переводит запись в {@code SENT}</li>
     *   <li>при неудаче помечает событие как {@code FAILED}</li>
     * </ul>
     * </p>
     *
     * <p>Входные данные:
     * отсутствуют — метод работает по расписанию.</p>
     *
     * <p>Выходные данные:
     * отсутствуют — побочные эффекты:
     * изменение записей в БД и отправка сообщений в Kafka.</p>
     */
    @Scheduled(fixedDelayString = "${app.outbox.processor.fixed-delay-ms:5000}")
    public void processOutbox() {

        // Получаем ограниченную пачку событий, ожидающих отправки.
        // Сортировка по createdAt нужна, чтобы отправлять события в порядке создания.
        List<OutboxEvent> events =
                outboxRepository.findByStatusOrderByCreatedAtAsc(
                        OutboxStatus.PENDING,
                        PageRequest.of(0, outboxBatchSize)
                );

        // Последовательно обрабатываем каждое событие из текущей пачки.
        for (OutboxEvent event : events) {
            processSingleEvent(event);
        }
    }

    /**
     * Обрабатывает одно outbox-событие из текущей пачки.
     *
     * <p>Каждое событие изолируем собственным try/catch,
     * чтобы один битый payload или один локальный сбой не срывал всю выборку.</p>
     */
    private void processSingleEvent(OutboxEvent event) {
        try {
            // Перед отправкой пытаемся "захватить" запись через compare-and-set update.
            // Если другой инстанс уже успел забрать этот event, текущий воркер должен его пропустить.
            if (!claimEventForProcessing(event)) {
                return;
            }

            // Полезную нагрузку вычисляем отдельно до вызова publisher-а,
            // чтобы повреждённый Base64 не уронил весь batch.
            byte[] payload = resolvePayloadForPublish(event);

            // Отправляем событие в Kafka.
            kafkaPublisher.sendAsync(
                    userSyncTopic,

                    // Ключ сообщения.
                    // Пока используем id outbox-события, чтобы не менять существующую схему partitioning без rollout-а.
                    event.getId().toString(),

                    // Полезная нагрузка события в protobuf-виде.
                    payload,

                    // Callback успешной отправки.
                    () -> markEventAsSent(event.getId(), event.getAggregateId(), event.getType()),

                    // Callback ошибки отправки.
                    failure -> markEventAsFailed(
                            event.getId(),
                            event.getAggregateId(),
                            event.getType(),
                            event.getRetries(),
                            failure
                    )
            );
        } catch (Exception processingFailure) {
            markEventAsFailed(
                    event.getId(),
                    event.getAggregateId(),
                    event.getType(),
                    event.getRetries(),
                    processingFailure
            );
        }
    }

    /**
     * Фиксирует, что Kafka broker уже подтвердил приём сообщения.
     *
     * <p>Это ещё не означает успех downstream-обработки.
     * Для окончательного завершения записи нужен отдельный ack
     * из consumer-а `KafkaResponseConsumer`.</p>
     */
    private void markEventAsSent(Long eventId, String aggregateId, OutboxEventType eventType) {
        if (!moveEventToStatus(eventId, OutboxStatus.PROCESSING, OutboxStatus.SENT, "broker_ack")) {
            return;
        }

        log.info(
                "Event {} sent to Kafka topic {} aggregateId={} type={}",
                eventId,
                userSyncTopic,
                aggregateId,
                eventType
        );
    }

    /**
     * Помечает событие как неуспешное и сохраняет подробности в логах.
     *
     * <p>Отдельно передаём Throwable,
     * чтобы не терять исходную причину сбоя отправки.</p>
     */
    private void markEventAsFailed(
            Long eventId,
            String aggregateId,
            OutboxEventType eventType,
            int retriesBeforePublish,
            Throwable failure
    ) {
        if (!markEventAsFailedIfCurrent(eventId, OutboxStatus.PROCESSING, "publish_failure", failure)) {
            return;
        }

        log.error(
                "Event {} failed to send to Kafka topic {} aggregateId={} type={} retries={} error={}",
                eventId,
                userSyncTopic,
                aggregateId,
                eventType,
                retriesBeforePublish + 1,
                failure.getMessage(),
                failure
        );

    }

    /**
     * Пытается перевести событие из {@code PENDING} в {@code PROCESSING}.
     *
     * <p>Отдельный compare-and-set переход снижает риск двойной отправки,
     * если одну и ту же запись одновременно увидели несколько инстансов сервиса.</p>
     */
    private boolean claimEventForProcessing(OutboxEvent event) {
        int updatedRows = outboxRepository.moveToStatusIfCurrent(
                event.getId(),
                OutboxStatus.PENDING,
                OutboxStatus.PROCESSING,
                Instant.now()
        );

        if (updatedRows == 0) {
            log.debug(
                    "Outbox event {} skipped because it was already claimed by another worker",
                    event.getId()
            );
            return false;
        }

        event.setStatus(OutboxStatus.PROCESSING);
        return true;
    }

    /**
     * Переводит событие в новый статус только если текущий статус совпадает с ожидаемым.
     *
     * <p>Так мы не перетираем запись, если её уже успел изменить другой поток
     * или внешний ack.</p>
     */
    private boolean moveEventToStatus(
            Long eventId,
            OutboxStatus expectedStatus,
            OutboxStatus nextStatus,
            String transitionReason
    ) {
        int updatedRows = outboxRepository.moveToStatusIfCurrent(
                eventId,
                expectedStatus,
                nextStatus,
                Instant.now()
        );

        if (updatedRows == 0) {
            log.warn(
                    "Outbox event {} status transition skipped: expectedStatus={} nextStatus={} reason={}",
                    eventId,
                    expectedStatus,
                    nextStatus,
                    transitionReason
            );
            return false;
        }

        return true;
    }

    /**
     * Переводит событие в {@code FAILED} и увеличивает retries
     * только из ожидаемого промежуточного статуса.
     */
    private boolean markEventAsFailedIfCurrent(
            Long eventId,
            OutboxStatus expectedStatus,
            String failureStage,
            Throwable failure
    ) {
        int updatedRows = outboxRepository.markAsFailedIfCurrent(
                eventId,
                expectedStatus,
                OutboxStatus.FAILED,
                Instant.now()
        );

        if (updatedRows == 0) {
            log.warn(
                    "Outbox event {} failed transition skipped: expectedStatus={} stage={} error={}",
                    eventId,
                    expectedStatus,
                    failureStage,
                    failure == null ? null : failure.getMessage()
            );
            return false;
        }

        return true;
    }

    /**
     * Выбирает payload, который должен уйти в Kafka.
     *
     * <p>Для обычных CREATE/UPDATE событий публикуем состояние "после".
     * Для потенциального DELETE, если payloadAfter отсутствует, используем снимок "до",
     * чтобы downstream всё равно получил контекст удаляемого пользователя.</p>
     */
    private byte[] resolvePayloadForPublish(OutboxEvent event) {
        byte[] payloadAfter = event.getPayloadAfter();
        if (payloadAfter != null) {
            return payloadAfter;
        }

        if (event.getType() == OutboxEventType.DELETED) {
            byte[] payloadBefore = event.getPayloadBefore();
            if (payloadBefore != null) {
                return payloadBefore;
            }
        }

        throw new IllegalStateException(
                "Outbox событие не содержит пригодного payload для publish: eventId=%s type=%s".formatted(
                        event.getId(),
                        event.getType()
                )
        );
    }

    /**
     * Нормализует topic из конфигурации и валидирует,
     * что сервис не стартует с пустым именем Kafka topic.
     */
    private String normalizeUserSyncTopic(String configuredTopic) {
        String normalizedTopic = configuredTopic == null ? "" : configuredTopic.trim();
        if (normalizedTopic.isBlank()) {
            throw new IllegalStateException("app.kafka.topics.user-sync не должен быть пустым");
        }
        return normalizedTopic;
    }

    /**
     * Валидирует размер пачки outbox-обработчика.
     */
    private int normalizeOutboxBatchSize(int configuredBatchSize) {
        if (configuredBatchSize <= 0) {
            throw new IllegalStateException("app.outbox.processor.batch-size должен быть больше 0");
        }
        return configuredBatchSize;
    }
}
