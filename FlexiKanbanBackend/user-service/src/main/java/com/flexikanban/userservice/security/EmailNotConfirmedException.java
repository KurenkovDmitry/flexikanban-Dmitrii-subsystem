package com.flexikanban.userservice.security;

import org.springframework.security.core.AuthenticationException;

/**
 * Исключение, сигнализирующее о том, что пользователь пытается пройти аутентификацию,
 * но его email еще не подтвержден.
 *
 * <p>Назначение:
 * используется в процессе логина (authentication flow), когда учетная запись существует,
 * пароль может быть корректным, но пользователь не завершил этап подтверждения email.</p>
 *
 * <p>Типичный сценарий:
 * <ol>
 *   <li>Пользователь регистрируется</li>
 *   <li>Ему отправляется email с подтверждением</li>
 *   <li>Он пытается войти ДО подтверждения</li>
 *   <li>Сервис выбрасывает EmailNotConfirmedException</li>
 * </ol>
 * </p>
 *
 * <p>Почему наследуется от AuthenticationException:
 * <ul>
 *   <li>Spring Security ожидает именно AuthenticationException в процессе аутентификации</li>
 *   <li>позволяет корректно обработать ошибку через AuthenticationEntryPoint или failure handler</li>
 *   <li>автоматически интегрируется в security filter chain</li>
 * </ul>
 * </p>
 *
 * <p>Как обрабатывается:
 * <ul>
 *   <li>может быть перехвачено в custom AuthenticationFailureHandler</li>
 *   <li>или в @ControllerAdvice (если пробрасывается выше)</li>
 *   <li>обычно мапится на HTTP 401 или 403 с понятным сообщением</li>
 * </ul>
 * </p>
 *
 * <p>Важно:
 * это НЕ ошибка "неверный пароль", а отдельный бизнес-кейс,
 * который часто требует отдельной UI-логики (например, кнопка "отправить письмо повторно").</p>
 */
public class EmailNotConfirmedException extends AuthenticationException {

    /**
     * Стандартный машинный код этого сценария.
     *
     * <p>Он позволяет frontend-у и handler-ам
     * опираться на стабильное техническое значение,
     * а не на разбор свободного текста ошибки.</p>
     */
    public static final String DEFAULT_REASON_CODE = "EMAIL_NOT_CONFIRMED";

    /**
     * Машинный код причины.
     */
    private final String reasonCode;

    /**
     * Конструктор исключения.
     *
     * @param msg человекочитаемое сообщение ошибки
     */
    public EmailNotConfirmedException(String msg) {
        this(DEFAULT_REASON_CODE, msg);
    }

    /**
     * Конструктор с явным machine-readable кодом.
     *
     * @param reasonCode технический код причины
     * @param msg человекочитаемое сообщение ошибки
     */
    public EmailNotConfirmedException(String reasonCode, String msg) {
        super(requireNonBlank(msg, "Сообщение EmailNotConfirmedException не должно быть пустым"));
        this.reasonCode = requireNonBlank(reasonCode, "Код EmailNotConfirmedException не должен быть пустым");
    }

    /**
     * @return машинный код ошибки
     */
    public String getReasonCode() {
        return reasonCode;
    }

    /**
     * Проверяет, что обязательное текстовое поле не пустое.
     */
    private static String requireNonBlank(String value, String errorMessage) {
        String normalizedValue = value == null ? "" : value.trim();
        if (normalizedValue.isBlank()) {
            throw new IllegalArgumentException(errorMessage);
        }
        return normalizedValue;
    }
}
