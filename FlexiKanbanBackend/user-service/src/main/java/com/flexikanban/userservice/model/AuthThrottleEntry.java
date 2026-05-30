package com.flexikanban.userservice.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;
import java.util.UUID;

/**
 * Сущность (Entity), представляющая запись троттлинга (ограничения попыток)
 * аутентификации или других чувствительных операций.
 *
 * <p>Назначение:
 * хранить агрегированную информацию о неудачных попытках (например, входа в систему)
 * в разрезе "scope + source + subject", чтобы:
 * <ul>
 *   <li>ограничивать частоту запросов (rate limiting)</li>
 *   <li>обнаруживать brute-force атаки</li>
 *   <li>обнаруживать password spray атаки</li>
 *   <li>временно блокировать источник или субъект</li>
 * </ul>
 * </p>
 *
 * <p>Уникальность записи:
 * комбинация (scope, source_key, subject_key) уникальна,
 * что означает одну агрегированную запись на конкретный сценарий.</p>
 *
 * <p>Пример:
 * <ul>
 *   <li>scope = LOGIN_BY_USERNAME</li>
 *   <li>source_key = IP адрес</li>
 *   <li>subject_key = username</li>
 * </ul>
 * </p>
 *
 * <p>Жизненный цикл:
 * <ul>
 *   <li>при первой ошибке создаётся запись</li>
 *   <li>с каждой ошибкой увеличивается счётчик attemptCount</li>
 *   <li>при превышении лимита выставляется blockedUntil</li>
 *   <li>после expiresAt запись считается устаревшей и может быть удалена</li>
 * </ul>
 * </p>
 */
@Entity
@Table(
        name = "auth_throttle_entry",
        uniqueConstraints = @UniqueConstraint(
                name = "auth_throttle_entry_scope_source_subject_uq",
                columnNames = {"scope", "source_key", "subject_key"}
        ),
        indexes = {
                @Index(name = "auth_throttle_entry_expires_at_idx", columnList = "expires_at"),
                @Index(name = "auth_throttle_entry_scope_source_idx", columnList = "scope, source_key")
        }
)
public class AuthThrottleEntry {

    /**
     * Уникальный идентификатор записи.
     *
     * <p>Генерируется автоматически (UUID).</p>
     */
    @Id
    @GeneratedValue
    private UUID id;

    /**
     * Область применения троттлинга (тип сценария).
     *
     * <p>Примеры:
     * <ul>
     *   <li>LOGIN_BY_USERNAME</li>
     *   <li>PASSWORD_RESET</li>
     *   <li>API_RATE_LIMIT</li>
     * </ul>
     * </p>
     *
     * <p>Хранится в БД как строка (EnumType.STRING).</p>
     */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private AuthThrottleScope scope;

    /**
     * Ключ источника запроса.
     *
     * <p>Используется для ограничения активности конкретного источника.</p>
     */
    @Column(name = "source_key", nullable = false, length = 64)
    private String sourceKey;

    /**
     * Ключ субъекта (цели атаки или действия).
     *
     * <p>Используется для защиты конкретного аккаунта.</p>
     */
    @Column(name = "subject_key", nullable = false, length = 64)
    private String subjectKey;

    /**
     * Количество неудачных попыток.
     *
     * <p>Инкрементируется при каждой ошибке.</p>
     */
    @Column(name = "attempt_count", nullable = false)
    private int attemptCount;

    /**
     * Время первой неудачной попытки в текущем окне.
     *
     * <p>Используется для расчёта "окна" троттлинга.</p>
     */
    @Column(name = "first_failure_at", nullable = false)
    private Instant firstFailureAt;

    /**
     * Время последней неудачной попытки.
     *
     * <p>Используется для анализа активности и расчёта блокировок.</p>
     */
    @Column(name = "last_failure_at", nullable = false)
    private Instant lastFailureAt;

    /**
     * Время, до которого субъект/источник заблокирован.
     *
     * <p>Если null — блокировки нет.</p>
     *
     * <p>Если текущее время меньше blockedUntil — запрос должен быть отклонён.</p>
     */
    @Column(name = "blocked_until")
    private Instant blockedUntil;

    /**
     * Время истечения записи (TTL).
     *
     * <p>После этого момента запись считается устаревшей и может быть удалена.</p>
     */
    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    /**
     * @return UUID идентификатор записи
     */
    public UUID getId() {
        return id;
    }

    /**
     * @param id UUID идентификатор записи
     */
    public void setId(UUID id) {
        this.id = id;
    }

    /**
     * @return область применения троттлинга
     */
    public AuthThrottleScope getScope() {
        return scope;
    }

    /**
     * @param scope тип сценария троттлинга
     */
    public void setScope(AuthThrottleScope scope) {
        this.scope = scope;
    }

    /**
     * @return ключ источника
     */
    public String getSourceKey() {
        return sourceKey;
    }

    /**
     * @param sourceKey ключ источника
     */
    public void setSourceKey(String sourceKey) {
        this.sourceKey = sourceKey;
    }

    /**
     * @return ключ субъекта
     */
    public String getSubjectKey() {
        return subjectKey;
    }

    /**
     * @param subjectKey ключ субъекта
     */
    public void setSubjectKey(String subjectKey) {
        this.subjectKey = subjectKey;
    }

    /**
     * @return количество неудачных попыток
     */
    public int getAttemptCount() {
        return attemptCount;
    }

    /**
     * @param attemptCount количество неудачных попыток
     */
    public void setAttemptCount(int attemptCount) {
        this.attemptCount = attemptCount;
    }

    /**
     * @return время первой ошибки
     */
    public Instant getFirstFailureAt() {
        return firstFailureAt;
    }

    /**
     * @param firstFailureAt время первой ошибки
     */
    public void setFirstFailureAt(Instant firstFailureAt) {
        this.firstFailureAt = firstFailureAt;
    }

    /**
     * @return время последней ошибки
     */
    public Instant getLastFailureAt() {
        return lastFailureAt;
    }

    /**
     * @param lastFailureAt время последней ошибки
     */
    public void setLastFailureAt(Instant lastFailureAt) {
        this.lastFailureAt = lastFailureAt;
    }

    /**
     * @return время окончания блокировки или null
     */
    public Instant getBlockedUntil() {
        return blockedUntil;
    }

    /**
     * @param blockedUntil время окончания блокировки
     */
    public void setBlockedUntil(Instant blockedUntil) {
        this.blockedUntil = blockedUntil;
    }

    /**
     * @return время истечения записи
     */
    public Instant getExpiresAt() {
        return expiresAt;
    }

    /**
     * @param expiresAt время истечения записи
     */
    public void setExpiresAt(Instant expiresAt) {
        this.expiresAt = expiresAt;
    }

    /**
     * Проверяет базовую консистентность записи перед сохранением.
     */
    @PrePersist
    @PreUpdate
    void validateBeforeSave() {
        if (scope == null) {
            throw new IllegalStateException("Scope записи троттлинга не должен быть пустым");
        }
        this.sourceKey = normalizeRequiredKey(sourceKey, "Ключ источника троттлинга");
        this.subjectKey = normalizeRequiredKey(subjectKey, "Ключ субъекта троттлинга");

        if (attemptCount < 0) {
            throw new IllegalStateException("Количество попыток троттлинга не может быть отрицательным");
        }
        if (firstFailureAt == null || lastFailureAt == null || expiresAt == null) {
            throw new IllegalStateException("Критичные временные поля троттлинга не должны быть пустыми");
        }
        if (firstFailureAt.isAfter(lastFailureAt)) {
            throw new IllegalStateException("Время первой ошибки не может быть позже времени последней ошибки");
        }
        if (blockedUntil != null && blockedUntil.isBefore(lastFailureAt)) {
            throw new IllegalStateException("Время блокировки не может быть раньше последней ошибки");
        }
        if (expiresAt.isBefore(lastFailureAt)) {
            throw new IllegalStateException("TTL записи троттлинга не может истечь раньше последней ошибки");
        }
    }

    /**
     * Убирает лишние пробелы и запрещает пустые ключи.
     */
    private String normalizeRequiredKey(String rawValue, String fieldName) {
        String normalizedValue = rawValue == null ? "" : rawValue.trim();
        if (normalizedValue.isBlank()) {
            throw new IllegalStateException(fieldName + " не должен быть пустым");
        }
        return normalizedValue;
    }
}
