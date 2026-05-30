package com.flexikanban.userservice.outbox;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.Base64;

/**
 * Сущность outbox-события (паттерн Outbox Pattern).
 *
 * <p>Назначение:
 * используется для гарантированной доставки событий (event-driven архитектура)
 * из сервиса в брокер сообщений (Kafka).</p>
 *
 * <p>Проблема, которую решает:
 * <ul>
 *   <li>избежание рассинхронизации между БД и брокером</li>
 *   <li>атомарность: запись в БД + событие фиксируются в одной транзакции</li>
 * </ul>
 * </p>
 *
 * <p>Типичный flow:
 * <ol>
 *   <li>в рамках транзакции сохраняется бизнес-сущность</li>
 *   <li>создаётся OutboxEvent со статусом {@link OutboxStatus#PENDING}</li>
 *   <li>фоновый процесс читает outbox и отправляет события в брокер</li>
 *   <li>статус меняется на {@link OutboxStatus#PROCESSING}, затем на {@link OutboxStatus#SENT} или {@link OutboxStatus#FAILED}</li>
 * </ol>
 * </p>
 */
@Entity
@Table(
        name = "outbox",
        indexes = @Index(name = "outbox_status_created_at_idx", columnList = "status, created_at")
)
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OutboxEvent {

    /**
     * Уникальный идентификатор события.
     *
     * <p>Используется автоинкремент (IDENTITY).</p>
     */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * Тип агрегата, к которому относится событие.
     *
     * <p>Сейчас в user-service реально используется только {@link OutboxAggregateType#USER},
     * но отдельное поле важно для диагностики и для будущего роста до multi-aggregate сценариев.</p>
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "aggregate_type", nullable = false)
    private OutboxAggregateType aggregateType;

    /**
     * Идентификатор агрегата.
     */
    @Column(name = "aggregate_id", nullable = false)
    private String aggregateId;

    /**
     * Тип события.
     *
     * <p>Enum убирает риск опечаток и делает rollback/publish логику типобезопасной.</p>
     */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private OutboxEventType type;

    /**
     * Состояние агрегата ПОСЛЕ изменения.
     *
     * <p>Хранится как:
     * protobuf -> byte[] -> Base64 -> String</p>
     *
     * <p>Почему Base64:
     * БД хранит текст (TEXT), а не бинарные данные.</p>
     */
    @Column(name = "payload_after", columnDefinition = "TEXT")
    private String payloadAfterBase64;  // protobuf -> Base64

    /**
     * Состояние агрегата ДО изменения.
     *
     * <p>Используется для:
     * <ul>
     *   <li>diff-логики</li>
     *   <li>audit</li>
     * </ul>
     * </p>
     */
    @Column(name = "payload_before", columnDefinition = "TEXT")
    private String payloadBeforeBase64; // protobuf -> Base64

    /**
     * Статус обработки события.
     *
     * <p>Enum ограничивает допустимые значения и убирает риск опечаток.</p>
     */
    @Column(nullable = false)
    @Enumerated(EnumType.STRING)
    private OutboxStatus status;

    /**
     * Количество попыток отправки.
     *
     * <p>Используется для retry-логики.</p>
     */
    @Column(nullable = false)
    private int retries;

    /**
     * Время создания события.
     */
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /**
     * Время последнего изменения записи outbox.
     *
     * <p>Поле нужно для:
     * <ul>
     *   <li>будущего watchdog-а по зависшим {@code PROCESSING}</li>
     *   <li>диагностики повторных ошибок</li>
     * </ul>
     * </p>
     */
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    /**
     * Нормализует и валидирует запись outbox перед сохранением в БД.
     */
    @PrePersist
    @PreUpdate
    void prepareForSave() {
        Instant now = Instant.now();

        // Для новой записи createdAt может не быть проставлен вручную,
        // поэтому безопасно заполняем его прямо здесь.
        if (createdAt == null) {
            createdAt = now;
        }

        // updatedAt обновляем на каждую запись в БД,
        // чтобы потом можно было анализировать «зависшие» события.
        updatedAt = now;

        requireNonNull(aggregateType, "Тип агрегата outbox");
        requireNonBlank(aggregateId, "Идентификатор агрегата outbox");
        requireNonNull(type, "Тип outbox-события");
        requireNonNull(status, "Статус outbox-события");

        if (retries < 0) {
            throw new IllegalStateException("Количество попыток outbox-события не может быть отрицательным");
        }
    }

    /**
     * Декодирует payloadAfter из Base64 в byte[].
     *
     * @return бинарное представление protobuf или null
     */
    public byte[] getPayloadAfter() {
        return decodePayload(payloadAfterBase64, "payload_after");
    }

    /**
     * Декодирует payloadBefore из Base64 в byte[].
     *
     * @return бинарное представление protobuf или null
     */
    public byte[] getPayloadBefore() {
        return decodePayload(payloadBeforeBase64, "payload_before");
    }

    /**
     * Безопасно декодирует Base64-представление protobuf-снимка.
     *
     * <p>Если данные повреждены, бросаем осмысленное исключение,
     * чтобы обработчик мог корректно пометить запись как проблемную,
     * а не падать с неочевидной причиной глубоко внутри Base64 decoder-а.</p>
     */
    private byte[] decodePayload(String encodedPayload, String payloadColumnName) {
        if (encodedPayload == null) {
            return null;
        }

        try {
            return Base64.getDecoder().decode(encodedPayload);
        } catch (IllegalArgumentException ex) {
            throw new IllegalStateException(
                    "Outbox payload повреждён: column=%s eventId=%s".formatted(payloadColumnName, id),
                    ex
            );
        }
    }

    /**
     * Проверяет обязательное ссылочное поле на null.
     */
    private void requireNonNull(Object value, String fieldName) {
        if (value == null) {
            throw new IllegalStateException(fieldName + " не должен быть null");
        }
    }

    /**
     * Проверяет обязательное строковое поле на пустое значение.
     */
    private void requireNonBlank(String rawValue, String fieldName) {
        if (rawValue == null || rawValue.trim().isEmpty()) {
            throw new IllegalStateException(fieldName + " не должен быть пустым");
        }
    }
}
