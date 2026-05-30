package com.flexikanban.userservice.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.flexikanban.userservice.validation.UserValidator;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * DTO-запрос для обновления профиля пользователя.
 *
 * <p>Особенность:
 * все поля опциональны — {@code null} означает "не изменять".</p>
 *
 * <p>Аннотации на полях используются как явное описание допустимой формы данных,
 * а реальная прикладная проверка вызывается через {@link #validateForPartialUpdate()},
 * чтобы контроллер сохранил текущий стабильный DTO-ответ на ошибки.</p>
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class UpdateUserRequest {

    /**
     * Шаблон для поля, которое может отсутствовать, но не может состоять только из пробелов.
     */
    private static final String OPTIONAL_NON_BLANK_PATTERN = "^(?!\\s*$).+";

    /**
     * Минимальная длина имени.
     */
    private static final int MIN_NAME_LENGTH = 2;

    /**
     * Максимальная длина имени.
     */
    private static final int MAX_NAME_LENGTH = 50;

    /**
     * Минимальная длина пароля.
     */
    private static final int MIN_PASSWORD_LENGTH = 8;

    /**
     * Максимальная длина пароля.
     */
    private static final int MAX_PASSWORD_LENGTH = 100;

    /**
     * Новое имя пользователя.
     */
    @Size(min = MIN_NAME_LENGTH, max = MAX_NAME_LENGTH, message = "Имя должно быть от 2 до 50 символов")
    @Pattern(regexp = OPTIONAL_NON_BLANK_PATTERN, message = "Имя не должно быть пустым")
    private String name;

    /**
     * Новый пароль пользователя.
     */
    @Size(min = MIN_PASSWORD_LENGTH, max = MAX_PASSWORD_LENGTH, message = "Пароль должен быть от 8 до 100 символов")
    @Pattern(regexp = OPTIONAL_NON_BLANK_PATTERN, message = "Пароль не должен быть пустым")
    private String password;

    /**
     * Флаг безопасного режима.
     */
    private Boolean safeMode;

    /**
     * Флаг подписки на маркетинговую рассылку.
     *
     * <p>При {@code true} сервис дополнительно фиксирует внутренний timestamp consent,
     * при {@code false} очищает его. Наружу этот timestamp пока не публикуется,
     * чтобы не ломать текущий API-контракт профиля.</p>
     */
    private Boolean marketingNewsletterSubscribed;

    /**
     * Флаг подписки на техническую рассылку.
     *
     * <p>Через этот канал пользователь получает security/operational письма,
     * например подтверждение нового входа в аккаунт.</p>
     */
    private Boolean technicalNewsletterSubscribed;

    /**
     * Выполняет прикладную валидацию patch-запроса.
     *
     * <p>Здесь используем тот же {@link UserValidator}, что и остальная доменная логика,
     * чтобы DTO и сервис не расходились по правилам имени и пароля.</p>
     */
    public void validateForPartialUpdate() {
        if (name != null) {
            UserValidator.validateName(name);
        }
        if (password != null) {
            UserValidator.validatePassword(password);
        }
    }

    /**
     * Возвращает новое имя пользователя.
     */
    public String getName() {
        return name;
    }

    /**
     * Устанавливает новое имя пользователя.
     */
    public void setName(String name) {
        this.name = name;
    }

    /**
     * Возвращает новый пароль пользователя.
     */
    public String getPassword() {
        return password;
    }

    /**
     * Устанавливает новый пароль пользователя.
     */
    public void setPassword(String password) {
        this.password = password;
    }

    /**
     * Возвращает новый флаг safe mode.
     */
    public Boolean getSafeMode() {
        return safeMode;
    }

    /**
     * Устанавливает новый флаг safe mode.
     */
    public void setSafeMode(Boolean safeMode) {
        this.safeMode = safeMode;
    }

    /**
     * Возвращает новый флаг маркетинговой подписки.
     */
    public Boolean getMarketingNewsletterSubscribed() {
        return marketingNewsletterSubscribed;
    }

    /**
     * Устанавливает новый флаг маркетинговой подписки.
     */
    public void setMarketingNewsletterSubscribed(Boolean marketingNewsletterSubscribed) {
        this.marketingNewsletterSubscribed = marketingNewsletterSubscribed;
    }

    /**
     * Возвращает новый флаг технической подписки.
     */
    public Boolean getTechnicalNewsletterSubscribed() {
        return technicalNewsletterSubscribed;
    }

    /**
     * Устанавливает новый флаг технической подписки.
     */
    public void setTechnicalNewsletterSubscribed(Boolean technicalNewsletterSubscribed) {
        this.technicalNewsletterSubscribed = technicalNewsletterSubscribed;
    }
}
