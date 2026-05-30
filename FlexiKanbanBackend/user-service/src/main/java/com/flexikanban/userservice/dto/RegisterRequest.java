package com.flexikanban.userservice.dto;

import com.flexikanban.userservice.validation.UserValidator;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * DTO-запрос для регистрации нового пользователя.
 *
 * <p>Назначение:
 * используется для передачи данных, необходимых для создания нового аккаунта
 * в системе (имя, email, пароль).</p>
 */
public class RegisterRequest {

    /**
     * Минимальная длина имени.
     */
    private static final int MIN_NAME_LENGTH = 2;

    /**
     * Максимальная длина имени.
     */
    private static final int MAX_NAME_LENGTH = 50;

    /**
     * Максимальная длина email.
     */
    private static final int MAX_EMAIL_LENGTH = 320;

    /**
     * Минимальная длина пароля.
     */
    private static final int MIN_PASSWORD_LENGTH = 8;

    /**
     * Максимальная длина пароля.
     */
    private static final int MAX_PASSWORD_LENGTH = 100;

    /**
     * Шаблон допустимых символов имени.
     *
     * <p>Синхронизирован с текущим {@link UserValidator#validateName(String)}.</p>
     */
    private static final String NAME_ALLOWED_PATTERN = "^[a-zA-Zа-яА-Я0-9_\\-\\s]+$";

    /**
     * Отображаемое имя пользователя.
     */
    @NotBlank(message = "Имя обязательно")
    @Size(min = MIN_NAME_LENGTH, max = MAX_NAME_LENGTH, message = "Имя должно быть от 2 до 50 символов")
    @Pattern(regexp = NAME_ALLOWED_PATTERN, message = "Имя содержит недопустимые символы")
    private String name;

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
    @Size(min = MIN_PASSWORD_LENGTH, max = MAX_PASSWORD_LENGTH, message = "Пароль должен быть от 8 до 100 символов")
    private String password;

    /**
     * Выполняет прикладную валидацию регистрационного запроса.
     *
     * <p>Метод сохраняет текущий контролируемый контракт ошибок в сервисном слое,
     * а аннотации остаются дополнительным машинно-читаемым описанием DTO.</p>
     */
    public void validateForRegistration() {
        UserValidator.validateName(name);

        String normalizedEmail = email == null ? null : email.trim();
        if (normalizedEmail != null && normalizedEmail.length() > MAX_EMAIL_LENGTH) {
            throw new IllegalArgumentException("Email не должен превышать 320 символов");
        }
        UserValidator.validateEmail(normalizedEmail);

        UserValidator.validatePassword(password);
    }

    /**
     * Возвращает имя пользователя.
     */
    public String getName() {
        return name;
    }

    /**
     * Устанавливает имя пользователя.
     */
    public void setName(String name) {
        this.name = name;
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
