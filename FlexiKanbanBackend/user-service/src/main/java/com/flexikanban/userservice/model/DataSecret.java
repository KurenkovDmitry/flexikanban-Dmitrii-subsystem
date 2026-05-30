package com.flexikanban.userservice.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapsId;
import jakarta.persistence.OneToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.util.UUID;

/**
 * Сущность, содержащая чувствительные (секретные) данные пользователя.
 *
 * <p>Назначение:
 * хранение данных, связанных с аутентификацией, отдельно от основной сущности пользователя
 * (AppUser), чтобы:
 * <ul>
 *   <li>логически разделить публичные и чувствительные данные</li>
 *   <li>ограничить доступ к критичным данным</li>
 *   <li>упростить аудит и безопасность</li>
 * </ul>
 * </p>
 *
 * <p>Связь:
 * жёсткая связь один-к-одному (OneToOne) с AppUser с общим первичным ключом (shared PK).</p>
 *
 * <p>Важно:
 * идентификатор (id) совпадает с id пользователя (AppUser.id).</p>
 */
@Entity
@Table(name = "data_secret")
public class DataSecret {

    /**
     * Идентификатор записи.
     *
     * <p>Совпадает с ID пользователя (AppUser.id).</p>
     *
     * <p>Не генерируется отдельно — берётся из связанной сущности AppUser.</p>
     */
    @Id
    private UUID id;

    /**
     * Хэш пароля пользователя.
     *
     * <p>Важно:
     * здесь НЕ должен храниться пароль в открытом виде.</p>
     */
    @Column(nullable = false)
    private String password;

    /**
     * Соль (salt), использованная при хэшировании пароля.
     */
    @Column(nullable = false)
    private String salt;

    /**
     * Связанный пользователь.
     *
     * <p>Аннотация @MapsId означает:
     * первичный ключ этой сущности берётся из AppUser.</p>
     *
     * <p>Это реализует shared primary key association.</p>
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
     * @return хэш пароля
     */
    public String getPassword() { return password; }

    /**
     * @param password хэш пароля
     */
    public void setPassword(String password) { this.password = password; }

    /**
     * @return соль
     */
    public String getSalt() { return salt; }

    /**
     * @param salt соль
     */
    public void setSalt(String salt) { this.salt = salt; }

    /**
     * @return связанный пользователь
     */
    public AppUser getAppUser() { return appUser; }

    /**
     * @param appUser пользователь
     */
    public void setAppUser(AppUser appUser) { this.appUser = appUser; }

    /**
     * Проверяет, что критичные поля действительно заполнены.
     */
    @PrePersist
    @PreUpdate
    void prepareForSave() {
        requireNonBlank(password, "Хэш пароля пользователя");
        requireNonBlank(salt, "Соль пользователя");
        if (appUser == null) {
            throw new IllegalStateException("Секретные данные должны быть привязаны к пользователю");
        }
    }

    /**
     * Запрещает сохранять пустые технические секреты.
     */
    private void requireNonBlank(String rawValue, String fieldName) {
        if (rawValue == null || rawValue.trim().isEmpty()) {
            throw new IllegalStateException(fieldName + " не должен быть пустым");
        }
    }

    /**
     * Возвращает безопасное строковое представление сущности без утечки секретов.
     *
     * <p>Даже если объект случайно попадёт в лог,
     * наружу уйдут только технические признаки наличия данных, а не сами секреты.</p>
     */
    @Override
    public String toString() {
        return "DataSecret{" +
                "id=" + id +
                ", passwordPresent=" + (password != null && !password.isBlank()) +
                ", saltPresent=" + (salt != null && !salt.isBlank()) +
                ", linkedToUser=" + (appUser != null) +
                '}';
    }
}
