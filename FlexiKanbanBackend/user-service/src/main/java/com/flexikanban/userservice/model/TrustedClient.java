package com.flexikanban.userservice.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;

import java.time.Instant;

/**
 * Сущность доверенного клиента (Trusted Client).
 *
 * <p>Назначение:
 * представляет внешний сервис / приложение, которому разрешено взаимодействовать
 * с системой (например через API, OAuth2, service-to-service интеграции).</p>
 *
 * <p>Типичные примеры:
 * <ul>
 *   <li>frontend-приложение</li>
 *   <li>мобильное приложение</li>
 *   <li>внутренний микросервис</li>
 *   <li>партнёрская система</li>
 * </ul>
 * </p>
 *
 * <p>Безопасность:
 * клиент аутентифицируется через clientId + secret (хранится в виде hash).</p>
 */
@Entity
@Table(
        name = "trusted_client",
        indexes = @Index(name = "trusted_client_active_idx", columnList = "active")
)
public class TrustedClient {

    /**
     * Уникальный идентификатор клиента.
     *
     * <p>Используется как публичный идентификатор.</p>
     *
     * <p>Важно:
     * не генерируется автоматически — должен задаваться явно.</p>
     */
    @Id
    @Column(name = "client_id", nullable = false, updatable = false, length = 128)
    private String clientId;

    /**
     * Отображаемое имя клиента.
     *
     * <p>Используется для UI, логов, админ-панели.</p>
     */
    @Column(name = "display_name", nullable = false)
    private String displayName;

    /**
     * Описание клиента.
     *
     * <p>Опциональное поле для пояснения назначения клиента.</p>
     */
    @Column(name = "description")
    private String description;

    /**
     * Хэш секрета клиента.
     *
     * <p>Важно:
     * <ul>
     *   <li>НЕ хранить секрет в открытом виде</li>
     *   <li>использовать bcrypt / argon2</li>
     * </ul>
     * </p>
     *
     * <p>Используется при аутентификации клиента.</p>
     */
    @Column(name = "secret_hash", nullable = false)
    private String secretHash;

    /**
     * Флаг активности клиента.
     *
     * <p>Если false — клиент заблокирован.</p>
     */
    @Column(name = "active", nullable = false)
    private boolean active = true;

    /**
     * Разрешено ли клиенту выполнять introspection токенов.
     *
     * <p>Introspection — проверка валидности токенов других клиентов.</p>
     *
     * <p>Важно:
     * потенциально чувствительная операция.</p>
     */
    @Column(name = "allow_introspection", nullable = false)
    private boolean allowIntrospection = false;

    /**
     * Время создания записи.
     */
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    /**
     * Время последнего обновления записи.
     */
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    /**
     * Время последнего использования клиента.
     *
     * <p>Обновляется при успешной аутентификации.</p>
     */
    @Column(name = "last_used_at")
    private Instant lastUsedAt;

    /**
     * Время последней ротации секрета.
     *
     * <p>Используется для политики безопасности.</p>
     */
    @Column(name = "last_rotated_at", nullable = false)
    private Instant lastRotatedAt;

    /**
     * Техническое поле с предыдущим secretHash.
     *
     * <p>Нужно только в памяти, чтобы понять, менялся ли секрет между загрузкой и сохранением.</p>
     */
    @Transient
    private String loadedSecretHash;

    /**
     * @return clientId
     */
    public String getClientId() {
        return clientId;
    }

    /**
     * @param clientId уникальный идентификатор клиента
     */
    public void setClientId(String clientId) {
        this.clientId = clientId;
    }

    /**
     * @return отображаемое имя
     */
    public String getDisplayName() {
        return displayName;
    }

    /**
     * @param displayName имя клиента
     */
    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    /**
     * @return описание клиента
     */
    public String getDescription() {
        return description;
    }

    /**
     * @param description описание клиента
     */
    public void setDescription(String description) {
        this.description = description;
    }

    /**
     * @return хэш секрета
     */
    public String getSecretHash() {
        return secretHash;
    }

    /**
     * @param secretHash хэш секрета
     */
    public void setSecretHash(String secretHash) {
        this.secretHash = secretHash;
    }

    /**
     * @return активен ли клиент
     */
    public boolean isActive() {
        return active;
    }

    /**
     * @param active флаг активности
     */
    public void setActive(boolean active) {
        this.active = active;
    }

    /**
     * @return разрешена ли introspection
     */
    public boolean isAllowIntrospection() {
        return allowIntrospection;
    }

    /**
     * @param allowIntrospection флаг разрешения introspection
     */
    public void setAllowIntrospection(boolean allowIntrospection) {
        this.allowIntrospection = allowIntrospection;
    }

    /**
     * @return время создания
     */
    public Instant getCreatedAt() {
        return createdAt;
    }

    /**
     * @param createdAt время создания
     */
    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    /**
     * @return время обновления
     */
    public Instant getUpdatedAt() {
        return updatedAt;
    }

    /**
     * @param updatedAt время обновления
     */
    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }

    /**
     * @return время последнего использования
     */
    public Instant getLastUsedAt() {
        return lastUsedAt;
    }

    /**
     * @param lastUsedAt время последнего использования
     */
    public void setLastUsedAt(Instant lastUsedAt) {
        this.lastUsedAt = lastUsedAt;
    }

    /**
     * @return время последней ротации секрета
     */
    public Instant getLastRotatedAt() {
        return lastRotatedAt;
    }

    /**
     * @param lastRotatedAt время ротации
     */
    public void setLastRotatedAt(Instant lastRotatedAt) {
        this.lastRotatedAt = lastRotatedAt;
    }

    /**
     * Запоминает хэш секрета, который был прочитан из БД.
     */
    @PostLoad
    public void rememberLoadedState() {
        this.loadedSecretHash = this.secretHash;
    }

    /**
     * Метод вызывается перед сохранением новой сущности.
     *
     * <p>Устанавливает значения по умолчанию для временных полей.</p>
     */
    @PrePersist
    public void prePersist() {
        Instant now = Instant.now();

        normalizeIdentityFields();

        // Если createdAt не задан — устанавливаем текущее время.
        if (createdAt == null) {
            createdAt = now;
        }

        // Для нового клиента первая выдача секрета одновременно считается ротацией.
        if (lastRotatedAt == null) {
            lastRotatedAt = now;
        }

        // updatedAt всегда отражает последнее изменение записи.
        updatedAt = now;
        loadedSecretHash = secretHash;
    }

    /**
     * Метод вызывается перед обновлением сущности.
     *
     * <p>Обновляет время последнего изменения и автоматически фиксирует ротацию,
     * если хэш секрета реально поменялся.</p>
     */
    @PreUpdate
    public void preUpdate() {
        Instant now = Instant.now();

        normalizeIdentityFields();
        updatedAt = now;

        // Если секрет изменился, обязательно обновляем lastRotatedAt,
        // даже если вызывающий код забыл сделать это сам.
        if (secretHashChanged()) {
            lastRotatedAt = now;
            loadedSecretHash = secretHash;
        } else if (lastRotatedAt == null) {
            lastRotatedAt = now;
        }
    }

    /**
     * Нормализует и валидирует ключевые строковые поля клиента.
     */
    private void normalizeIdentityFields() {
        this.clientId = normalizeRequiredText(clientId, "Идентификатор trusted client");
        this.displayName = normalizeRequiredText(displayName, "Отображаемое имя trusted client");
        this.secretHash = normalizeRequiredText(secretHash, "Хэш секрета trusted client");
        this.description = normalizeOptionalText(description);
    }

    /**
     * Проверяет обязательный текстовый атрибут.
     */
    private String normalizeRequiredText(String rawValue, String fieldName) {
        String normalizedValue = rawValue == null ? "" : rawValue.trim();
        if (normalizedValue.isBlank()) {
            throw new IllegalStateException(fieldName + " не должен быть пустым");
        }
        return normalizedValue;
    }

    /**
     * Приводит необязательное описание к одному виду.
     */
    private String normalizeOptionalText(String rawValue) {
        if (rawValue == null) {
            return null;
        }

        String normalizedValue = rawValue.trim();
        return normalizedValue.isEmpty() ? null : normalizedValue;
    }

    /**
     * @return true, если секрет клиента был заменён после загрузки сущности
     */
    private boolean secretHashChanged() {
        return loadedSecretHash != null && !loadedSecretHash.equals(secretHash);
    }
}
