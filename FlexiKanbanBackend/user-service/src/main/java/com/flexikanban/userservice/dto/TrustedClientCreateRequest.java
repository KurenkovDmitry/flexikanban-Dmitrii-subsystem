package com.flexikanban.userservice.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * DTO-запрос для создания доверенного клиента (Trusted Client).
 *
 * <p>Так как этот DTO влияет на выдачу чувствительного доступа,
 * здесь убраны неявные опасные defaults для introspection.</p>
 */
public class TrustedClientCreateRequest {

    /**
     * Безопасное значение по умолчанию для активности нового клиента.
     */
    private static final boolean DEFAULT_ACTIVE = true;

    /**
     * Безопасное значение по умолчанию для права introspection.
     *
     * <p>Принцип минимально необходимых прав: если право явно не запросили, оно не выдается.</p>
     */
    private static final boolean DEFAULT_ALLOW_INTROSPECTION = false;

    /**
     * Отображаемое имя клиента.
     */
    @NotBlank(message = "displayName is required")
    private String displayName;

    /**
     * Описание клиента.
     */
    private String description;

    /**
     * Флаг активности клиента.
     */
    private Boolean active = DEFAULT_ACTIVE;

    /**
     * Флаг разрешения introspection.
     */
    private Boolean allowIntrospection = DEFAULT_ALLOW_INTROSPECTION;

    /**
     * Выполняет прикладную валидацию create-запроса.
     */
    public void validateForCreate() {
        if (displayName == null || displayName.trim().isBlank()) {
            throw new IllegalArgumentException("displayName is required");
        }
    }

    /**
     * Возвращает признак активности с учётом безопасного default.
     */
    public boolean resolveActiveOrDefault() {
        return active == null ? DEFAULT_ACTIVE : active;
    }

    /**
     * Возвращает признак права introspection с учётом безопасного default.
     */
    public boolean resolveAllowIntrospectionOrDefault() {
        return allowIntrospection != null && allowIntrospection;
    }

    /**
     * Возвращает отображаемое имя клиента.
     */
    public String getDisplayName() {
        return displayName;
    }

    /**
     * Устанавливает отображаемое имя клиента.
     */
    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    /**
     * Возвращает описание клиента.
     */
    public String getDescription() {
        return description;
    }

    /**
     * Устанавливает описание клиента.
     */
    public void setDescription(String description) {
        this.description = description;
    }

    /**
     * Возвращает флаг активности клиента.
     */
    public Boolean getActive() {
        return active;
    }

    /**
     * Устанавливает флаг активности клиента.
     */
    public void setActive(Boolean active) {
        this.active = active;
    }

    /**
     * Возвращает флаг разрешения introspection.
     */
    public Boolean getAllowIntrospection() {
        return allowIntrospection;
    }

    /**
     * Устанавливает флаг разрешения introspection.
     */
    public void setAllowIntrospection(Boolean allowIntrospection) {
        this.allowIntrospection = allowIntrospection;
    }
}
