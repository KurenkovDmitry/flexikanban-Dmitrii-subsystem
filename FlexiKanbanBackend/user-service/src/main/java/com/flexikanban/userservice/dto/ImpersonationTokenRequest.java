package com.flexikanban.userservice.dto;

/**
 * DTO-запрос для создания impersonation (подменного) access token.
 *
 * <p>Важно:
 * этот DTO не содержит жёстких статических Bean Validation ограничений
 * на requestedBy и временные поля, потому что фактические лимиты зависят
 * от runtime-конфигурации и cross-field правил в InternalController.</p>
 */
public class ImpersonationTokenRequest {

    /**
     * Идентификатор пользователя, от имени которого будет выдан токен.
     *
     * <p>Фактическая проверка UUID и существования пользователя выполняется в контроллер.</p>
     */
    private String userId;

    /**
     * Идентификатор инициатора impersonation.
     *
     * <p>Ограничение длины и разрешённый набор символов проверяются в контроллере,
     * потому что максимальная длина берется из конфигурации
     * {@code user.internal.impersonation.requested-by-max-length}.</p>
     */
    private String requestedBy;

    /**
     * Дата и время истечения основного impersonation token.
     *
     * <p>Максимальный TTL тоже проверяется в контроллер,
     * так как он зависит от конфигурации и текущего времени.</p>
     */
    private String expiresAt;

    /**
     * Дата и время окончания delete-доступа.
     *
     * <p>Cross-field правило {@code deleteAccessExpiresAt <= expiresAt}
     * осознанно проверяется в контроллер, а не в DTO.</p>
     */
    private String deleteAccessExpiresAt;

    /**
     * Возвращает userId пользователя, от имени которого будет создан токен.
     */
    public String getUserId() {
        return userId;
    }

    /**
     * Устанавливает userId пользователя.
     */
    public void setUserId(String userId) {
        this.userId = userId;
    }

    /**
     * Возвращает идентификатор инициатора impersonation.
     */
    public String getRequestedBy() {
        return requestedBy;
    }

    /**
     * Устанавливает инициатора impersonation.
     */
    public void setRequestedBy(String requestedBy) {
        this.requestedBy = requestedBy;
    }

    /**
     * Возвращает дату истечения основного impersonation token.
     */
    public String getExpiresAt() {
        return expiresAt;
    }

    /**
     * Устанавливает дату истечения impersonation token.
     */
    public void setExpiresAt(String expiresAt) {
        this.expiresAt = expiresAt;
    }

    /**
     * Возвращает дату истечения delete-доступа.
     */
    public String getDeleteAccessExpiresAt() {
        return deleteAccessExpiresAt;
    }

    /**
     * Устанавливает дату истечения delete-доступа.
     */
    public void setDeleteAccessExpiresAt(String deleteAccessExpiresAt) {
        this.deleteAccessExpiresAt = deleteAccessExpiresAt;
    }
}
