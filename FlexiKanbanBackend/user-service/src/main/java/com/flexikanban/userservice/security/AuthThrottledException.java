package com.flexikanban.userservice.security;

/**
 * Исключение, сигнализирующее о срабатывании механизма троттлинга (rate limiting)
 * при попытке аутентификации.
 *
 * <p>Назначение:
 * используется в сервисах аутентификации для остановки дальнейшей обработки запроса,
 * если превышено допустимое количество попыток</p>
 *
 * <p>Как используется:
 * <ul>
 *   <li>выбрасывается в сервисе при превышении лимита попыток</li>
 *   <li>перехватывается глобальным exception handler'ом</li>
 *   <li>конвертируется в HTTP-ответ</li>
 *   <li>в ответе может использоваться retryAfterSeconds для заголовка Retry-After</li>
 * </ul>
 * </p>
 *
 * <p>Почему RuntimeException:
 * <ul>
 *   <li>не требует обязательного try/catch</li>
 *   <li>удобно пробрасывается вверх по стеку до слоя web</li>
 * </ul>
 * </p>
 *
 * <p>Важно:
 * <ul>
 *   <li>retryAfterSeconds — ключевой параметр для клиента (когда можно повторить попытку)</li>
 *   <li>code — машинно-обрабатываемый код ошибки</li>
 * </ul>
 * </p>
 */
public class AuthThrottledException extends RuntimeException {

    /**
     * Количество секунд, через которое клиенту разрешено повторить попытку.
     *
     * <p>Используется:
     * <ul>
     *   <li>в HTTP заголовке Retry-After</li>
     *   <li>в теле ответа для UI/клиента</li>
     * </ul>
     * </p>
     *
     * <p>Пример:
     * retryAfterSeconds = 60 -> повторить через 1 минуту</p>
     */
    private final long retryAfterSeconds;

    /**
     * Машинный код ошибки.
     *
     * <p>Используется для:
     * <ul>
     *   <li>frontend-логики (разные UI-сценарии)</li>
     *   <li>логирования и аналитики</li>
     *   <li>межсервисного взаимодействия</li>
     * </ul>
     * </p>
     */
    private final String code;

    /**
     * Конструктор исключения троттлинга.
     *
     * @param message человекочитаемое сообщение ошибки
     * @param code машинный код ошибки
     * @param retryAfterSeconds количество секунд до следующей разрешенной попытки
     */
    public AuthThrottledException(String message, String code, long retryAfterSeconds) {
        super(requireNonBlank(message, "Сообщение AuthThrottledException не должно быть пустым"));

        // Сохраняем машинный код ошибки
        this.code = requireNonBlank(code, "Код AuthThrottledException не должен быть пустым");

        // Сохраняем время ожидания перед повторной попыткой
        this.retryAfterSeconds = requireNonNegativeRetryAfter(retryAfterSeconds);
    }

    /**
     * Возвращает время ожидания перед повторной попыткой.
     *
     * @return количество секунд (>= 0)
     */
    public long getRetryAfterSeconds() {
        return retryAfterSeconds;
    }

    /**
     * Возвращает машинный код ошибки.
     *
     * @return строковый код ошибки (не null)
     */
    public String getCode() {
        return code;
    }

    /**
     * Возвращает компактное и безопасное строковое представление исключения.
     *
     * <p>Это упрощает диагностику в логах,
     * не заставляя разбирать stack trace ради кода и retry-after.</p>
     */
    @Override
    public String toString() {
        return "AuthThrottledException{"
                + "code='" + code + '\''
                + ", retryAfterSeconds=" + retryAfterSeconds
                + ", message='" + getMessage() + '\''
                + '}';
    }

    /**
     * Проверяет обязательное текстовое поле.
     */
    private static String requireNonBlank(String value, String errorMessage) {
        String normalizedValue = value == null ? "" : value.trim();
        if (normalizedValue.isBlank()) {
            throw new IllegalArgumentException(errorMessage);
        }
        return normalizedValue;
    }

    /**
     * Проверяет, что retry-after не уходит в отрицательные значения.
     */
    private static long requireNonNegativeRetryAfter(long retryAfterSeconds) {
        if (retryAfterSeconds < 0) {
            throw new IllegalArgumentException("retryAfterSeconds не должен быть отрицательным");
        }
        return retryAfterSeconds;
    }
}
