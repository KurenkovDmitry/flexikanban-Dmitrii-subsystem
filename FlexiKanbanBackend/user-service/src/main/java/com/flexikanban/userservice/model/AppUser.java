package com.flexikanban.userservice.model;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.OneToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.PrimaryKeyJoinColumn;
import jakarta.persistence.Table;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Основная сущность пользователя в системе.
 *
 * <p>Назначение:
 * хранит базовую информацию о пользователе и выступает агрегатным корнем
 * для связанных сущностей (Who, Roles, DataSecret и т.д.).</p>
 *
 * <p>Важно:
 * данный класс является JPA Entity и напрямую мапится на таблицу {@code app_user}.</p>
 *
 * <p>Архитектурно:
 * AppUser — это центральная точка, вокруг которой строятся:
 * <ul>
 *   <li>аутентификация (через Who + DataSecret)</li>
 *   <li>авторизация (через Roles)</li>
 *   <li>состояние аккаунта (locked, safeMode и др.)</li>
 * </ul>
 * </p>
 */
@Entity
@Table(name = "app_user")
public class AppUser {

    /**
     * Уникальный идентификатор пользователя.
     *
     * <p>Генерируется автоматически.</p>
     *
     * <p>Тип UUID:
     * <ul>
     *   <li>подходит для распределенных систем</li>
     *   <li>не требует централизованного генератора</li>
     * </ul>
     * </p>
     */
    @Id
    @GeneratedValue
    private UUID id;

    /**
     * Отображаемое имя пользователя.
     */
    @Column(nullable = false)
    private String name;

    /**
     * Признак блокировки аккаунта.
     *
     * <p>true — пользователь заблокирован</p>
     */
    @Column(nullable = false)
    private boolean locked;

    /**
     * Признак активности пользователя.
     *
     * <p>true — аккаунт активен</p>
     */
    @Column(nullable = false)
    private boolean enable;

    /**
     * Доменное поле (игровая логика).
     *
     * <p>Сигнализирует, завершил ли пользователь "игру".</p>
     */
    @Column(nullable = false)
    private boolean endedGame;

    /**
     * Признак включенного безопасного режима.
     *
     * <p>Может ограничивать доступ к чувствительным операциям.</p>
     */
    @Column(nullable = false)
    private boolean safeMode;

    /**
     * Подписка на маркетинговую рассылку.
     *
     * <p>Имеет юридическое значение (GDPR/consent).</p>
     */
    @Column(name = "marketing_newsletter_subscribed", nullable = false)
    private boolean marketingNewsletterSubscribed;

    /**
     * Подписка на техническую рассылку.
     *
     * <p>Используется для security/operational писем,
     * например уведомлений о новом входе в аккаунт.</p>
     */
    @Column(name = "technical_newsletter_subscribed", nullable = false)
    private boolean technicalNewsletterSubscribed;

    /**
     * Время последнего явного согласия на маркетинговую рассылку.
     *
     * <p>Нужно для privacy/GDPR-контекста:
     * одного только boolean-флага недостаточно, чтобы понимать,
     * что у текущего opt-in есть связанный момент выдачи consent.</p>
     */
    @Column(name = "marketing_consent_given_at")
    private LocalDateTime marketingConsentGivenAt;

    /**
     * URL аватара пользователя.
     */
    @Column(name = "avatar_url")
    private String avatarUrl;

    /**
     * Время последнего обновления записи.
     *
     * <p>Используется для:
     * <ul>
     *   <li>incremental sync (gRPC syncUsers)</li>
     *   <li>аудита</li>
     * </ul>
     * </p>
     */
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    /**
     * Секретные данные пользователя (пароль, salt и т.д.).
     *
     * <p>One-to-One связь.</p>
     *
     * <p>Важно:
     * cascade = ALL означает, что:
     * <ul>
     *   <li>при удалении AppUser удалится и DataSecret</li>
     * </ul>
     * </p>
     */
    @OneToOne(mappedBy = "appUser", cascade = CascadeType.ALL)
    @PrimaryKeyJoinColumn
    private DataSecret dataSecret;

    /**
     * Сущность идентификации пользователя (email и т.д.).
     */
    @OneToOne(mappedBy = "appUser", cascade = CascadeType.ALL)
    @PrimaryKeyJoinColumn
    private Who who;

    /**
     * Роли пользователя.
     *
     * <p>Используется для авторизации.</p>
     */
    @OneToOne(mappedBy = "appUser", cascade = CascadeType.ALL)
    @PrimaryKeyJoinColumn
    private Roles roles;

    /**
     * Токен подтверждения email.
     *
     * <p>Не всегда существует (nullable).</p>
     */
    @OneToOne(mappedBy = "appUser", cascade = CascadeType.ALL)
    private ConfirmationToken confirmationToken;

    // ===== Геттеры/сеттеры =====

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public boolean isLocked() { return locked; }
    public void setLocked(boolean locked) { this.locked = locked; }
    public boolean isEnable() { return enable; }
    public void setEnable(boolean enable) { this.enable = enable; }
    public boolean isEndedGame() { return endedGame; }
    public void setEndedGame(boolean endedGame) { this.endedGame = endedGame; }
    public boolean isSafeMode() { return safeMode; }
    public void setSafeMode(boolean safeMode) { this.safeMode = safeMode; }
    public boolean isMarketingNewsletterSubscribed() { return marketingNewsletterSubscribed; }
    public void setMarketingNewsletterSubscribed(boolean marketingNewsletterSubscribed) {
        this.marketingNewsletterSubscribed = marketingNewsletterSubscribed;
    }
    public boolean isTechnicalNewsletterSubscribed() { return technicalNewsletterSubscribed; }
    public void setTechnicalNewsletterSubscribed(boolean technicalNewsletterSubscribed) {
        this.technicalNewsletterSubscribed = technicalNewsletterSubscribed;
    }
    public LocalDateTime getMarketingConsentGivenAt() { return marketingConsentGivenAt; }
    public void setMarketingConsentGivenAt(LocalDateTime marketingConsentGivenAt) {
        this.marketingConsentGivenAt = marketingConsentGivenAt;
    }
    public String getAvatarUrl() { return avatarUrl; }
    public void setAvatarUrl(String avatarUrl) { this.avatarUrl = avatarUrl; }
    /**
     * @return время последнего обновления записи пользователя
     */
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    /**
     * @param updatedAt время последнего обновления записи пользователя
     */
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
    public DataSecret getDataSecret() { return dataSecret; }
    public void setDataSecret(DataSecret dataSecret) {
        this.dataSecret = dataSecret;
        synchronizeDataSecretOwner(dataSecret);
    }
    public Who getWho() { return who; }
    public void setWho(Who who) {
        this.who = who;
        synchronizeWhoOwner(who);
    }
    public Roles getRoles() { return roles; }
    public void setRoles(Roles roles) {
        this.roles = roles;
        synchronizeRolesOwner(roles);
    }
    public ConfirmationToken getConfirmationToken() { return confirmationToken; }
    public void setConfirmationToken(ConfirmationToken confirmationToken) {
        this.confirmationToken = confirmationToken;
        synchronizeConfirmationTokenOwner(confirmationToken);
    }

    /**
     * Подготавливает сущность к сохранению.
     *
     * <p>Здесь приводим строковые поля к предсказуемому виду,
     * чтобы в БД не копились пробелы и «пустые, но не null» значения.</p>
     */
    @PrePersist
    @PreUpdate
    void prepareForSave() {
        this.name = normalizeRequiredName(name);
        this.avatarUrl = normalizeOptionalAvatarUrl(avatarUrl);
        this.updatedAt = LocalDateTime.now();
    }

    /**
     * Нормализует обязательное имя пользователя.
     */
    private String normalizeRequiredName(String rawName) {
        String normalizedName = rawName == null ? "" : rawName.trim();
        if (normalizedName.isBlank()) {
            throw new IllegalStateException("Имя пользователя не должно быть пустым");
        }
        return normalizedName;
    }

    /**
     * Нормализует необязательный URL аватара.
     *
     * <p>Пустые строки превращаем в null,
     * чтобы не плодить в БД несколько вариантов «пустого значения».</p>
     */
    private String normalizeOptionalAvatarUrl(String rawAvatarUrl) {
        if (rawAvatarUrl == null) {
            return null;
        }

        String normalizedAvatarUrl = rawAvatarUrl.trim();
        return normalizedAvatarUrl.isEmpty() ? null : normalizedAvatarUrl;
    }

    /**
     * Держит двустороннюю связь AppUser <-> DataSecret в согласованном состоянии.
     */
    private void synchronizeDataSecretOwner(DataSecret linkedDataSecret) {
        if (linkedDataSecret != null && linkedDataSecret.getAppUser() != this) {
            linkedDataSecret.setAppUser(this);
        }
    }

    /**
     * Держит двустороннюю связь AppUser <-> Who в согласованном состоянии.
     */
    private void synchronizeWhoOwner(Who linkedWho) {
        if (linkedWho != null && linkedWho.getAppUser() != this) {
            linkedWho.setAppUser(this);
        }
    }

    /**
     * Держит двустороннюю связь AppUser <-> Roles в согласованном состоянии.
     */
    private void synchronizeRolesOwner(Roles linkedRoles) {
        if (linkedRoles != null && linkedRoles.getAppUser() != this) {
            linkedRoles.setAppUser(this);
        }
    }

    /**
     * Держит двустороннюю связь AppUser <-> ConfirmationToken в согласованном состоянии.
     */
    private void synchronizeConfirmationTokenOwner(ConfirmationToken linkedConfirmationToken) {
        if (linkedConfirmationToken != null && linkedConfirmationToken.getAppUser() != this) {
            linkedConfirmationToken.setAppUser(this);
        }
    }
}
