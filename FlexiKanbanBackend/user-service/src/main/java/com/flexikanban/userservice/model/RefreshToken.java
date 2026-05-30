package com.flexikanban.userservice.model;

import com.flexikanban.userservice.security.OpaqueTokenSupport;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

/**
 * Сущность, представляющая refresh-токен (токен обновления доступа).
 *
 * <p>Назначение:
 * используется в механизме аутентификации,
 * чтобы:
 * <ul>
 *   <li>обновлять access-токен без повторного ввода логина/пароля</li>
 *   <li>поддерживать "долгую сессию" пользователя</li>
 * </ul>
 * </p>
 *
 * <p>Типичный сценарий:
 * <ol>
 *   <li>пользователь логинится -> получает access + refresh токен</li>
 *   <li>access токен истекает</li>
 *   <li>клиент отправляет refresh токен</li>
 *   <li>сервер проверяет его и выдаёт новый access токен</li>
 * </ol>
 * </p>
 *
 * <p>Важно:
 * refresh токен — это чувствительный секрет, его компрометация
 * даёт возможность получать новые access токены.</p>
 */
@Entity
@Table(
        name = "refresh_tokens",
        indexes = {
                @Index(name = "refresh_tokens_app_user_id_idx", columnList = "app_user_id"),
                @Index(name = "refresh_tokens_expiry_date_idx", columnList = "expiry_date"),
                @Index(name = "refresh_tokens_owner_user_activity_idx", columnList = "app_user_id,last_used_at,created_at")
        }
)
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RefreshToken {

    /**
     * Максимальная длина SHA-256 hash в hex-формате.
     */
    private static final int TOKEN_HASH_LENGTH = OpaqueTokenSupport.SHA_256_HEX_LENGTH;

    /**
     * Максимальная длина сохранённого user-agent.
     *
     * <p>Храним его только как техническую подсказку для пользователя,
     * а не как доверенный security-идентификатор устройства.</p>
     */
    private static final int USER_AGENT_MAX_LENGTH = 512;

    /**
     * Уникальный идентификатор токена.
     *
     * <p>UUID генерируется автоматически.</p>
     */
    @Id
    @GeneratedValue
    @Column(columnDefinition = "UUID", updatable = false, nullable = false)
    private UUID id;

    /**
     * Сырой refresh token, который нужен только в runtime.
     *
     * <p>В БД это значение больше не хранится для новых записей:
     * там сохраняется только SHA-256 hash в {@link #tokenHash}.</p>
     */
    @Transient
    private String token;

    /**
     * Legacy-колонка со старым plaintext token.
     *
     * <p>Оставлена только на переходный период,
     * чтобы уже выданные refresh cookie не стали невалидными одномоментно.</p>
     */
    @Column(name = "token", unique = true)
    private String legacyToken;

    /**
     * SHA-256 hash сырого refresh token.
     *
     * <p>Именно по этому полю сервис ищет и проверяет все новые токены.</p>
     */
    @Column(name = "token_hash", length = TOKEN_HASH_LENGTH)
    private String tokenHash;

    /**
     * UUID пользователя, которому принадлежит токен.
     *
     * <p>Это основной owner-key для серверной сессии и её FK-привязки к пользователю.</p>
     */
    @Column(name = "app_user_id", columnDefinition = "UUID", nullable = false)
    private UUID appUserId;

    /**
     * Нормализованный email пользователя, которому принадлежит токен.
     *
     * <p>Поле временно дублируется рядом с {@link #appUserId} для совместимости rollout
     * и человекочитаемого логирования.</p>
     */
    @Column(nullable = false)
    private String email;

    /**
     * Время создания session-записи.
     *
     * <p>Это поле нужно, чтобы:
     * <ul>
     *   <li>показывать пользователю список активных сессий</li>
     *   <li>детерминированно вытеснять самые старые сессии при лимите</li>
     * </ul>
     * </p>
     */
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    /**
     * Последний момент использования сессии.
     *
     * <p>Сейчас обновляется при refresh-ротации и позволяет
     * отделять давно забытые сессии от реально живых.</p>
     */
    @Column(name = "last_used_at", nullable = false)
    private Instant lastUsedAt;

    /**
     * Нормализованный user-agent браузера/клиента.
     *
     * <p>Это только человекочитаемая подсказка для списка сессий.
     * Нельзя использовать поле как единственный фактор доверия.</p>
     */
    @Column(name = "user_agent", length = USER_AGENT_MAX_LENGTH)
    private String userAgent;

    /**
     * Время истечения refresh токена.
     *
     * <p>После этого момента токен считается недействительным.</p>
     */
    @Column(name = "expiry_date", nullable = false)
    private Instant expiryDate;

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    /**
     * @return сырой refresh token для немедленной выдачи клиенту
     */
    public String getToken() {
        return token;
    }

    /**
     * Устанавливает новый сырой refresh token и сразу подготавливает его hash.
     *
     * @param token новое сырoе значение, которое будет выдано клиенту
     */
    public void setToken(String token) {
        String normalizedToken = normalizeOptionalSecretValue(token);
        this.token = normalizedToken;

        // Как только у нас появился новый сырой токен,
        // сразу переводим сущность в защищённый режим хранения через hash.
        if (normalizedToken != null) {
            this.tokenHash = OpaqueTokenSupport.sha256Hex(normalizedToken);
            this.legacyToken = null;
        }
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public UUID getAppUserId() {
        return appUserId;
    }

    public void setAppUserId(UUID appUserId) {
        this.appUserId = appUserId;
    }

    public Instant getExpiryDate() {
        return expiryDate;
    }

    public void setExpiryDate(Instant expiryDate) {
        this.expiryDate = expiryDate;
    }

    /**
     * @return время создания сессии
     */
    public Instant getCreatedAt() {
        return createdAt;
    }

    /**
     * Устанавливает время создания session-записи.
     */
    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    /**
     * @return время последнего использования сессии
     */
    public Instant getLastUsedAt() {
        return lastUsedAt;
    }

    /**
     * Устанавливает время последнего использования session-записи.
     */
    public void setLastUsedAt(Instant lastUsedAt) {
        this.lastUsedAt = lastUsedAt;
    }

    /**
     * @return нормализованный user-agent или null
     */
    public String getUserAgent() {
        return userAgent;
    }

    /**
     * Сохраняет безопасно нормализованный user-agent.
     */
    public void setUserAgent(String userAgent) {
        this.userAgent = normalizeOptionalUserAgent(userAgent);
    }

    /**
     * @return SHA-256 hash токена, если запись уже переведена на защищённое хранение
     */
    public String getTokenHash() {
        return tokenHash;
    }

    /**
     * Нормализует и валидирует запись перед сохранением.
     */
    @PrePersist
    @PreUpdate
    void prepareForSave() {
        this.token = normalizeOptionalSecretValue(token);

        // Важно: Lombok Builder и AllArgsConstructor заполняют поля напрямую,
        // обходя setToken(...). Поэтому на lifecycle-этапе ещё раз гарантируем,
        // что для сырого runtime token обязательно будет рассчитан hash.
        if (this.token != null) {
            this.tokenHash = OpaqueTokenSupport.sha256Hex(this.token);
            this.legacyToken = null;
        } else {
            this.legacyToken = normalizeOptionalSecretValue(legacyToken);
            this.tokenHash = normalizeOptionalTokenHash(tokenHash);
        }
        this.appUserId = normalizeRequiredAppUserId(appUserId);
        this.email = normalizeRequiredEmail(email);
        this.createdAt = normalizeRequiredCreatedAt(createdAt);
        this.lastUsedAt = normalizeRequiredLastUsedAt(lastUsedAt, createdAt);
        this.userAgent = normalizeOptionalUserAgent(userAgent);

        // Для новых записей достаточно tokenHash.
        // Для старых legacy-строк временно допускаем plaintext token,
        // пока rollout обратной совместимости полностью не завершён.
        if (this.tokenHash == null && this.legacyToken == null) {
            throw new IllegalStateException("Refresh token не должен быть пустым");
        }
        if (this.expiryDate == null) {
            throw new IllegalStateException("Срок действия refresh token не должен быть пустым");
        }
    }

    /**
     * Возвращает безопасное строковое представление сущности.
     *
     * <p>Сырой token намеренно не включаем,
     * чтобы его нельзя было случайно утянуть в логи.</p>
     */
    @Override
    public String toString() {
        return "RefreshToken{" +
                "id=" + id +
                ", appUserId=" + appUserId +
                ", email='" + email + '\'' +
                ", createdAt=" + createdAt +
                ", lastUsedAt=" + lastUsedAt +
                ", expiryDate=" + expiryDate +
                ", hasUserAgent=" + (userAgent != null) +
                ", storageMode='" + (tokenHash != null ? "hash" : "legacy-plaintext") + '\'' +
                '}';
    }

    /**
     * Нормализует необязательное чувствительное значение.
     */
    private String normalizeOptionalSecretValue(String rawToken) {
        if (rawToken == null) {
            return null;
        }

        String normalizedToken = rawToken.trim();
        return normalizedToken.isBlank() ? null : normalizedToken;
    }

    /**
     * Нормализует email владельца токена.
     */
    private String normalizeRequiredEmail(String rawEmail) {
        String normalizedEmail = rawEmail == null ? "" : rawEmail.trim().toLowerCase(Locale.ROOT);
        if (normalizedEmail.isBlank()) {
            throw new IllegalStateException("Email владельца refresh token не должен быть пустым");
        }
        return normalizedEmail;
    }

    /**
     * Проверяет наличие owner user id.
     */
    private UUID normalizeRequiredAppUserId(UUID rawAppUserId) {
        if (rawAppUserId == null) {
            throw new IllegalStateException("Пользователь-владелец refresh token не должен быть пустым");
        }
        return rawAppUserId;
    }

    /**
     * Проверяет, что сохранённый hash токена имеет ожидаемый формат.
     */
    private String normalizeOptionalTokenHash(String rawTokenHash) {
        String normalizedTokenHash = normalizeOptionalSecretValue(rawTokenHash);
        if (normalizedTokenHash == null) {
            return null;
        }
        if (!OpaqueTokenSupport.isSha256Hex(normalizedTokenHash)) {
            throw new IllegalStateException("Hash refresh token должен быть SHA-256 в hex-формате");
        }
        return normalizedTokenHash;
    }

    /**
     * Гарантирует наличие момента создания session-записи.
     */
    private Instant normalizeRequiredCreatedAt(Instant rawCreatedAt) {
        return rawCreatedAt == null ? Instant.now() : rawCreatedAt;
    }

    /**
     * Гарантирует наличие и корректный порядок времени последнего использования.
     */
    private Instant normalizeRequiredLastUsedAt(Instant rawLastUsedAt, Instant normalizedCreatedAt) {
        Instant safeLastUsedAt = rawLastUsedAt == null ? normalizedCreatedAt : rawLastUsedAt;
        if (safeLastUsedAt.isBefore(normalizedCreatedAt)) {
            throw new IllegalStateException("Время последнего использования refresh token не может быть раньше создания");
        }
        return safeLastUsedAt;
    }

    /**
     * Нормализует user-agent до безопасного для хранения размера.
     */
    private String normalizeOptionalUserAgent(String rawUserAgent) {
        String normalizedUserAgent = normalizeOptionalSecretValue(rawUserAgent);
        if (normalizedUserAgent == null) {
            return null;
        }
        if (normalizedUserAgent.length() <= USER_AGENT_MAX_LENGTH) {
            return normalizedUserAgent;
        }
        return normalizedUserAgent.substring(0, USER_AGENT_MAX_LENGTH);
    }
}
