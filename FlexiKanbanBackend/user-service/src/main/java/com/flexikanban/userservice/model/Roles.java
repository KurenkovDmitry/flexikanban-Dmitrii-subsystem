package com.flexikanban.userservice.model;

import com.vladmihalcea.hibernate.type.json.JsonType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapsId;
import jakarta.persistence.OneToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import org.hibernate.annotations.Type;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Сущность, представляющая роли и права пользователя.
 *
 * <p>Назначение:
 * хранение информации о ролях пользователя в гибком формате (JSON),
 * что позволяет:
 * <ul>
 *   <li>динамически добавлять новые роли без изменения схемы БД</li>
 *   <li>хранить сложные структуры прав (например permissions, scopes)</li>
 *   <li>поддерживать кастомные настройки ролей</li>
 * </ul>
 * </p>
 *
 * <p>Формат хранения:
 * используется jsonb (PostgreSQL), что даёт:
 * <ul>
 *   <li>эффективное хранение JSON</li>
 *   <li>возможность индексации и поиска по JSON</li>
 * </ul>
 * </p>
 *
 * <p>Связь:
 * OneToOne с AppUser с общим первичным ключом (shared PK).</p>
 */
@Entity
@Table(name = "roles")
public class Roles {

    /**
     * Идентификатор записи.
     *
     * <p>Совпадает с ID пользователя (AppUser.id).</p>
     */
    @Id
    private UUID id;

    /**
     * JSON-структура ролей пользователя.
     *
     * <p>Тип:
     * Map<String, Object> — максимально гибкий, но небезопасный с точки зрения типизации.</p>
     */
    @Type(JsonType.class)
    @Column(name = "app_user_role", columnDefinition = "jsonb", nullable = false)
    private Map<String, Object> appUserRole = new HashMap<>();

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
     * @return JSON-структура ролей
     */
    public Map<String, Object> getAppUserRole() { return appUserRole; }

    /**
     * @param appUserRole JSON-структура ролей
     */
    public void setAppUserRole(Map<String, Object> appUserRole) {
        this.appUserRole = appUserRole == null ? new HashMap<>() : new HashMap<>(appUserRole);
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
     * Гарантирует, что JSON-карта ролей не останется null.
     */
    @PrePersist
    @PreUpdate
    void prepareForSave() {
        if (this.appUserRole == null) {
            this.appUserRole = new HashMap<>();
        }
    }
}
