package com.flexikanban.userservice.dto;

/**
 * DTO-ответ при обновлении профиля пользователя.
 *
 * <p>Ответ сделан явно структурированным:
 * кроме message теперь есть машинно-читаемый {@code code},
 * чтобы frontend и интеграции не зависели от текста сообщения.</p>
 */
public class UpdateUserResponse {

    /**
     * Код успешного обновления профиля.
     */
    private static final String PROFILE_UPDATED_CODE = "PROFILE_UPDATED";

    /**
     * Код ошибки валидации входных данных.
     */
    private static final String PROFILE_VALIDATION_FAILED_CODE = "PROFILE_UPDATE_VALIDATION_FAILED";

    /**
     * Код общей серверной ошибки обновления.
     */
    private static final String PROFILE_UPDATE_FAILED_CODE = "PROFILE_UPDATE_FAILED";

    /**
     * Текст успешного обновления.
     */
    private static final String PROFILE_UPDATED_MESSAGE = "Профиль обновлен";

    /**
     * Унифицированный текст внутренней ошибки.
     */
    private static final String PROFILE_UPDATE_FAILED_MESSAGE = "Ошибка при обновлении";

    /**
     * Флаг успешности операции.
     */
    private boolean success;

    /**
     * Сообщение для клиента.
     */
    private String message;

    /**
     * Машинно-читаемый код результата.
     */
    private String code;

    /**
     * Новый JWT access token.
     *
     * <p>Поле не должно попадать в toString/logs.</p>
     */
    private String accessToken;

    /**
     * Пустой конструктор нужен Jackson для сериализации/десериализации.
     */
    public UpdateUserResponse() {
    }

    /**
     * Полный конструктор ответа.
     */
    public UpdateUserResponse(boolean success, String message, String code, String accessToken) {
        this.success = success;
        this.message = message;
        this.code = code;
        this.accessToken = accessToken;
    }

    /**
     * Собирает успешный ответ профиля.
     */
    public static UpdateUserResponse success(String accessToken) {
        return new UpdateUserResponse(true, PROFILE_UPDATED_MESSAGE, PROFILE_UPDATED_CODE, accessToken);
    }

    /**
     * Собирает ответ для ошибки валидации.
     */
    public static UpdateUserResponse validationError(String message) {
        return new UpdateUserResponse(false, message, PROFILE_VALIDATION_FAILED_CODE, null);
    }

    /**
     * Собирает ответ для внутренней ошибки.
     */
    public static UpdateUserResponse internalError() {
        return new UpdateUserResponse(false, PROFILE_UPDATE_FAILED_MESSAGE, PROFILE_UPDATE_FAILED_CODE, null);
    }

    /**
     * Возвращает флаг успеха.
     */
    public boolean isSuccess() {
        return success;
    }

    /**
     * Устанавливает флаг успеха.
     */
    public void setSuccess(boolean success) {
        this.success = success;
    }

    /**
     * Возвращает сообщение.
     */
    public String getMessage() {
        return message;
    }

    /**
     * Устанавливает сообщение.
     */
    public void setMessage(String message) {
        this.message = message;
    }

    /**
     * Возвращает машинный код результата.
     */
    public String getCode() {
        return code;
    }

    /**
     * Устанавливает машинный код результата.
     */
    public void setCode(String code) {
        this.code = code;
    }

    /**
     * Возвращает новый access token.
     */
    public String getAccessToken() {
        return accessToken;
    }

    /**
     * Устанавливает новый access token.
     */
    public void setAccessToken(String accessToken) {
        this.accessToken = accessToken;
    }
}
