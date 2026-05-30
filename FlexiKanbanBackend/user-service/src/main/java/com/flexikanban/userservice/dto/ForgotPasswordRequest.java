package com.flexikanban.userservice.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Size;

/**
 * DTO-запрос для инициации сценария восстановления пароля.
 *
 * <p>Важно:
 * сам endpoint намеренно отвечает одинаково успешно,
 * поэтому контроллер не включает жёсткий {@code @Valid} на этом DTO.
 * Аннотации здесь нужны как контракт формы данных и для документации схемы.</p>
 */
public class ForgotPasswordRequest {

    /**
     * Верхняя граница длины email.
     */
    private static final int MAX_EMAIL_LENGTH = 320;

    /**
     * Email пользователя, для которого запрошено восстановление пароля.
     */
    @Email(message = "Email имеет некорректный формат")
    @Size(max = MAX_EMAIL_LENGTH, message = "Email не должен превышать 320 символов")
    private String email;

    /**
     * Возвращает email пользователя.
     */
    public String getEmail() {
        return email;
    }

    /**
     * Устанавливает email пользователя.
     */
    public void setEmail(String email) {
        this.email = email;
    }
}
