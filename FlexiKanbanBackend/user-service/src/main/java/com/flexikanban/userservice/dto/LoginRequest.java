package com.flexikanban.userservice.dto;

import com.flexikanban.userservice.validation.UserValidator;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * DTO-запрос для аутентификации пользователя (логин).
 *
 * <p>Назначение:
 * используется для передачи учетных данных пользователя
 * (email + пароль) от клиента к серверу для выполнения аутентификации.</p>
 *
 * <p>Типичный HTTP-запрос:
 * <pre>
 * POST /api/users/auth/login
 * {
 *   "email": "user@example.com",
 *   "password": "plainPassword"
 * }
 * </pre>
 * </p>
 *
 * <p>Важно:
 * <ul>
 *   <li>пароль передается в открытом виде только по HTTPS</li>
 *   <li>пароль не должен логироваться</li>
 *   <li>ранняя валидация нужна, чтобы не отправлять в auth flow заведомо битый запрос</li>
 * </ul>
 * </p>
 */
public class LoginRequest {

    /**
     * Верхняя граница длины email.
     *
     * <p>320 символов — общепринятая безопасная верхняя граница для email-адреса.</p>
     */
    private static final int MAX_EMAIL_LENGTH = 320;

    /**
     * Верхняя граница длины пароля.
     *
     * <p>Ограничение синхронизировано с текущей серверной password policy.</p>
     */
    private static final int MAX_PASSWORD_LENGTH = 100;

    /**
     * Email пользователя.
     */
    @NotBlank(message = "Email обязателен")
    @Email(message = "Email имеет некорректный формат")
    @Size(max = MAX_EMAIL_LENGTH, message = "Email не должен превышать 320 символов")
    private String email;

    /**
     * Пароль пользователя в открытом виде.
     */
    @NotBlank(message = "Пароль обязателен")
    @Size(max = MAX_PASSWORD_LENGTH, message = "Пароль не должен превышать 100 символов")
    private String password;

    /**
     * Выполняет прикладную валидацию login-запроса.
     *
     * <p>Bean Validation аннотации оставлены для схемы и будущего расширения,
     * а этот метод используется уже сейчас, чтобы сохранить контролируемый
     * формат ошибок в текущем auth flow.</p>
     */
    public void validateForAuthentication() {
        if (email == null || email.trim().isBlank()) {
            throw new IllegalArgumentException("Email обязателен");
        }

        String normalizedEmail = email.trim();
        if (normalizedEmail.length() > MAX_EMAIL_LENGTH) {
            throw new IllegalArgumentException("Email не должен превышать 320 символов");
        }
        UserValidator.validateEmail(normalizedEmail);

        if (password == null || password.isBlank()) {
            throw new IllegalArgumentException("Пароль обязателен");
        }
        if (password.length() > MAX_PASSWORD_LENGTH) {
            throw new IllegalArgumentException("Пароль не должен превышать 100 символов");
        }
    }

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

    /**
     * Возвращает пароль пользователя.
     */
    public String getPassword() {
        return password;
    }

    /**
     * Устанавливает пароль пользователя.
     */
    public void setPassword(String password) {
        this.password = password;
    }
}
