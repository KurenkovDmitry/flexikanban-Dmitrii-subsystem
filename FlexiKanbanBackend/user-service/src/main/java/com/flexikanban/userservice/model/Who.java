package com.flexikanban.userservice.model;

import com.vladmihalcea.hibernate.type.json.JsonType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapsId;
import jakarta.persistence.OneToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import org.hibernate.annotations.Type;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Сущность, содержащая идентификационные и коммуникационные данные пользователя.
 *
 * <p>Название "Who" отражает идею:
 * "кто этот пользователь" с точки зрения контактов и взаимодействий.</p>
 *
 * <p>Назначение:
 * <ul>
 *   <li>хранение email пользователя</li>
 *   <li>хранение последних сообщений/взаимодействий</li>
 * </ul>
 * </p>
 *
 * <p>Связь:
 * OneToOne с AppUser с общим первичным ключом (shared PK).</p>
 */
@Entity
@Table(
        name = "who",
        indexes = @Index(name = "who_email_idx", columnList = "email")
)
public class Who {

    /**
     * Идентификатор записи.
     *
     * <p>Совпадает с ID пользователя (AppUser.id).</p>
     */
    @Id
    private UUID id;

    /**
     * Email пользователя.
     *
     * <p>Используется как основной идентификатор для входа или коммуникации.</p>
     */
    @Column(nullable = false)
    private String email;

    /**
     * JSON-структура последних сообщений пользователя.
     *
     * <p>Назначение:
     * хранение недавних событий/сообщений.</p>
     *
     * <p>Важно:
     * Map<String, Object> не типобезопасен.</p>
     */
    @Type(JsonType.class)
    @Column(name = "recent_messages", columnDefinition = "jsonb")
    private Map<String, Object> recentMessages = new HashMap<>();

    /**
     * Связанный пользователь.
     *
     * <p>@MapsId означает:
     * ID берётся из AppUser.</p>
     */
    @OneToOne(optional = false)
    @MapsId
    @JoinColumn(name = "id", nullable = false)
    private AppUser appUser;

    /**
     * @return UUID пользователя / записи
     */
    public UUID getId() { return id; }

    /**
     * @param id UUID пользователя
     */
    public void setId(UUID id) { this.id = id; }

    /**
     * @return email пользователя
     */
    public String getEmail() { return email; }

    /**
     * @param email email пользователя
     */
    public void setEmail(String email) { this.email = email; }

    /**
     * @return JSON с последними сообщениями
     */
    public Map<String, Object> getRecentMessages() { return recentMessages; }

    /**
     * @param recentMessages JSON с сообщениями
     */
    public void setRecentMessages(Map<String, Object> recentMessages) {
        this.recentMessages = recentMessages == null ? new HashMap<>() : new HashMap<>(recentMessages);
    }

    /**
     * @return связанный пользователь
     */
    public AppUser getAppUser() { return appUser; }

    /**
     * @param appUser пользователь
     */
    public void setAppUser(AppUser appUser) { this.appUser = appUser; }

    /**
     * Подготавливает запись перед сохранением.
     *
     * <p>Email приводим к каноническому виду,
     * чтобы поиск и уникальность на уровне приложения были предсказуемыми.</p>
     */
    @PrePersist
    @PreUpdate
    void prepareForSave() {
        this.email = normalizeEmail(email);
        if (this.recentMessages == null) {
            this.recentMessages = new HashMap<>();
        }
    }

    /**
     * Нормализует email: убирает пробелы по краям и приводит к нижнему регистру.
     */
    private String normalizeEmail(String rawEmail) {
        String normalizedEmail = rawEmail == null ? "" : rawEmail.trim().toLowerCase(Locale.ROOT);
        if (normalizedEmail.isBlank()) {
            throw new IllegalStateException("Email пользователя не должен быть пустым");
        }
        return normalizedEmail;
    }
}
