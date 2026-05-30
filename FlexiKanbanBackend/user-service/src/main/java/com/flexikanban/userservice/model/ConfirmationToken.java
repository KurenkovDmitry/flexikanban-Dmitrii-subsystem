package com.flexikanban.userservice.model;

import com.flexikanban.userservice.security.OpaqueTokenSupport;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import jakarta.persistence.UniqueConstraint;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Сущность, представляющая токен подтверждения пользователя.
 *
 * <p>Назначение:
 * используется для подтверждения различных действий пользователя.</p>
 *
 * <p>Жизненный цикл токена:
 * <ul>
 *   <li>создаётся при регистрации или запросе действия</li>
 *   <li>имеет время жизни (expiresAt)</li>
 *   <li>при успешном использовании заполняется confirmedAt</li>
 * </ul>
 * </p>
 *
 * <p>Связь:
 * один токен связан с одним пользователем (OneToOne).</p>
 */
@Entity
@Table(
        name = "confirmation_token",
        uniqueConstraints = @UniqueConstraint(name = "confirmation_token_app_user_id_uq", columnNames = "app_user_id"),
        indexes = {
                @Index(name = "confirmation_token_token_idx", columnList = "token"),
                @Index(name = "confirmation_token_token_hash_idx", columnList = "token_hash")
        }
)
public class ConfirmationToken {

    /**
     * Максимальная длина SHA-256 hash в hex-формате.
     */
    private static final int TOKEN_HASH_LENGTH = OpaqueTokenSupport.SHA_256_HEX_LENGTH;

    /**
     * Первичный ключ токена.
     *
     * <p>UUID генерируется автоматически.</p>
     */
    @Id
    @GeneratedValue
    @Column(name = "confirmation_token_pkey", nullable = false, updatable = false)
    private UUID confirmationTokenPkey;

    /**
     * Сырой токен подтверждения, который нужен только в runtime.
     *
     * <p>При новых сохранениях в БД попадает не это значение,
     * а только его SHA-256 hash.</p>
     */
    @Transient
    private String token;

    /**
     * Legacy-колонка со старым plaintext token.
     */
    @Column(name = "token")
    private String legacyToken;

    /**
     * SHA-256 hash токена подтверждения.
     */
    @Column(name = "token_hash", length = TOKEN_HASH_LENGTH)
    private String tokenHash;

    /**
     * Время подтверждения токена.
     *
     * <p>Если null — токен ещё не использован.</p>
     */
    @Column(name = "confirmed_at")
    private LocalDateTime confirmedAt;

    /**
     * Время создания токена.
     *
     * <p>Используется для аудита и вычисления срока жизни.</p>
     */
    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    /**
     * Время истечения токена.
     *
     * <p>После этого времени токен считается недействительным.</p>
     */
    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;

    /**
     * Связанный пользователь.
     *
     * <p>Каждый токен принадлежит конкретному пользователю.</p>
     */
    @OneToOne(optional = false)
    @JoinColumn(name = "app_user_id", nullable = false, unique = true)
    private AppUser appUser;

    /**
     * @return UUID токена (первичный ключ)
     */
    public UUID getConfirmationTokenPkey() {
        return confirmationTokenPkey;
    }

    /**
     * @param confirmationTokenPkey UUID токена
     */
    public void setConfirmationTokenPkey(UUID confirmationTokenPkey) {
        this.confirmationTokenPkey = confirmationTokenPkey;
    }

    /**
     * @return сырой токен для одноразовой отправки пользователю
     */
    public String getToken() {
        return token;
    }

    /**
     * Устанавливает новый сырой токен и сразу подготавливает его hash.
     *
     * @param token новое сырoе значение, которое будет вставлено в email-ссылку
     */
    public void setToken(String token) {
        String normalizedToken = normalizeOptionalSecretValue(token);
        this.token = normalizedToken;

        // Новые токены сразу готовим к защищённому хранению в БД.
        if (normalizedToken != null) {
            this.tokenHash = OpaqueTokenSupport.sha256Hex(normalizedToken);
            this.legacyToken = null;
        }
    }

    /**
     * @return время подтверждения или null
     */
    public LocalDateTime getConfirmedAt() {
        return confirmedAt;
    }

    /**
     * @param confirmedAt время подтверждения
     */
    public void setConfirmedAt(LocalDateTime confirmedAt) {
        this.confirmedAt = confirmedAt;
    }

    /**
     * @return время создания токена
     */
    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    /**
     * @param createdAt время создания
     */
    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    /**
     * @return время истечения токена
     */
    public LocalDateTime getExpiresAt() {
        return expiresAt;
    }

    /**
     * @param expiresAt время истечения
     */
    public void setExpiresAt(LocalDateTime expiresAt) {
        this.expiresAt = expiresAt;
    }

    /**
     * @return связанный пользователь
     */
    public AppUser getAppUser() {
        return appUser;
    }

    /**
     * @param appUser пользователь
     */
    public void setAppUser(AppUser appUser) {
        this.appUser = appUser;
    }

    /**
     * @return SHA-256 hash токена, если запись уже хранится в защищённом виде
     */
    public String getTokenHash() {
        return tokenHash;
    }

    /**
     * Валидирует и нормализует запись перед сохранением.
     */
    @PrePersist
    @PreUpdate
    void prepareForSave() {
        this.token = normalizeOptionalSecretValue(token);

        // Важно: Lombok Builder/конструкторы могут заполнять поля напрямую,
        // обходя setToken(...). Поэтому здесь ещё раз гарантируем расчёт hash,
        // если сырой runtime token всё ещё присутствует в объекте.
        if (this.token != null) {
            this.tokenHash = OpaqueTokenSupport.sha256Hex(this.token);
            this.legacyToken = null;
        } else {
            this.legacyToken = normalizeOptionalSecretValue(legacyToken);
            this.tokenHash = normalizeOptionalTokenHash(tokenHash);
        }
        if (this.appUser == null) {
            throw new IllegalStateException("Confirmation token должен быть привязан к пользователю");
        }
        if (this.tokenHash == null && this.legacyToken == null) {
            throw new IllegalStateException("Confirmation token не должен быть пустым");
        }

        if (this.createdAt == null) {
            this.createdAt = LocalDateTime.now();
        }
        if (this.expiresAt == null) {
            throw new IllegalStateException("Время истечения confirmation token не должно быть пустым");
        }
        if (!this.expiresAt.isAfter(this.createdAt)) {
            throw new IllegalStateException("Время истечения confirmation token должно быть позже времени создания");
        }
        if (this.confirmedAt != null && this.confirmedAt.isBefore(this.createdAt)) {
            throw new IllegalStateException("Время подтверждения token не может быть раньше времени создания");
        }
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
     * Проверяет, что сохранённый hash токена имеет ожидаемый формат.
     */
    private String normalizeOptionalTokenHash(String rawTokenHash) {
        String normalizedTokenHash = normalizeOptionalSecretValue(rawTokenHash);
        if (normalizedTokenHash == null) {
            return null;
        }
        if (!OpaqueTokenSupport.isSha256Hex(normalizedTokenHash)) {
            throw new IllegalStateException("Hash confirmation token должен быть SHA-256 в hex-формате");
        }
        return normalizedTokenHash;
    }

    /**
     * Возвращает безопасное строковое представление без утечки токена.
     */
    @Override
    public String toString() {
        return "ConfirmationToken{" +
                "confirmationTokenPkey=" + confirmationTokenPkey +
                ", confirmedAt=" + confirmedAt +
                ", createdAt=" + createdAt +
                ", expiresAt=" + expiresAt +
                ", storageMode='" + (tokenHash != null ? "hash" : "legacy-plaintext") + '\'' +
                '}';
    }
}
