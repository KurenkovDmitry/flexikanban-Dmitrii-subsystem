package com.flexikanban.userservice.dto;

import jakarta.validation.constraints.Pattern;

/**
 * DTO-запрос для частичного обновления доверенного клиента.
 *
 * <p>Все поля опциональны. Если поле не передано, оно не изменяется.</p>
 */
public class TrustedClientUpdateRequest {

    /**
     * Шаблон для optional-поля, которое не должно состоять только из пробелов.
     */
    private static final String OPTIONAL_NON_BLANK_PATTERN = "^(?!\\s*$).+";

    /**
     * Новое отображаемое имя клиента.
     */
    @Pattern(regexp = OPTIONAL_NON_BLANK_PATTERN, message = "displayName must not be blank when provided")
    private String displayName;

    /**
     * Новое описание клиента.
     */
    private String description;

    /**
     * Новый флаг активности клиента.
     */
    private Boolean active;

    /**
     * Новый флаг разрешения introspection.
     */
    private Boolean allowIntrospection;

    /**
     * Выполняет прикладную валидацию patch-запроса.
     */
    public void validateForUpdate() {
        if (displayName != null && displayName.trim().isBlank()) {
            throw new IllegalArgumentException("displayName is required");
        }
    }

    /**
     * Возвращает новое имя клиента.
     */
    public String getDisplayName() {
        return displayName;
    }

    /**
     * Устанавливает новое имя клиента.
     */
    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    /**
     * Возвращает новое описание клиента.
     */
    public String getDescription() {
        return description;
    }

    /**
     * Устанавливает новое описание клиента.
     */
    public void setDescription(String description) {
        this.description = description;
    }

    /**
     * Возвращает новый статус активности клиента.
     */
    public Boolean getActive() {
        return active;
    }

    /**
     * Устанавливает новый статус активности клиента.
     */
    public void setActive(Boolean active) {
        this.active = active;
    }

    /**
     * Возвращает новый флаг introspection.
     */
    public Boolean getAllowIntrospection() {
        return allowIntrospection;
    }

    /**
     * Устанавливает новый флаг introspection.
     */
    public void setAllowIntrospection(Boolean allowIntrospection) {
        this.allowIntrospection = allowIntrospection;
    }
}
