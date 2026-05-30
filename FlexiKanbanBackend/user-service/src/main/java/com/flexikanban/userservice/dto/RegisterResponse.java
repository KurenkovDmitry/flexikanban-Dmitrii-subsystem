package com.flexikanban.userservice.dto;

/**
 * DTO-ответ на успешную регистрацию пользователя.
 *
 * <p>Ответ расширен машинно-читаемыми полями,
 * чтобы клиент не зависел только от текста сообщения.</p>
 */
public class RegisterResponse {

    /**
     * Код успешной регистрации с ожиданием подтверждения email.
     */
    private static final String REGISTERED_PENDING_CONFIRMATION_CODE = "REGISTERED_PENDING_CONFIRMATION";

    /**
     * Стандартное сообщение успешной регистрации.
     */
    private static final String REGISTERED_PENDING_CONFIRMATION_MESSAGE = "Регистрация успешна, подтвердите email";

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
     * Пустой конструктор нужен Jackson.
     */
    public RegisterResponse() {
    }

    /**
     * Полный конструктор ответа.
     */
    public RegisterResponse(boolean success, String message, String code) {
        this.success = success;
        this.message = message;
        this.code = code;
    }

    /**
     * Собирает стандартный успешный ответ регистрации.
     */
    public static RegisterResponse pendingEmailConfirmation() {
        return new RegisterResponse(true, REGISTERED_PENDING_CONFIRMATION_MESSAGE, REGISTERED_PENDING_CONFIRMATION_CODE);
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
}
