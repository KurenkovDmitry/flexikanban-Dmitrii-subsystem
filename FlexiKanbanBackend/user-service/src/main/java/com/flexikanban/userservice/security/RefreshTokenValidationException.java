package com.flexikanban.userservice.security;

/**
 * Исключение, сигнализирующее о том, что refresh token не прошёл проверку.
 *
 * <p>Назначение этого класса простое:
 * дать controller-слою стабильный и понятный тип ошибки,
 * чтобы refresh endpoint не зависел от сырых RuntimeException
 * и не был привязан к текстам внутренних сообщений.</p>
 */
public class RefreshTokenValidationException extends RuntimeException {

    /**
     * Короткий технический код причины.
     *
     * <p>Он нужен для логирования и внутренней диагностики,
     * но не обязан полностью раскрываться наружу клиенту.</p>
     */
    private final String reasonCode;

    /**
     * @param reasonCode технический код причины
     * @param message человеко-читаемое описание ошибки
     */
    public RefreshTokenValidationException(String reasonCode, String message) {
        super(requireNonBlank(message, "Сообщение RefreshTokenValidationException не должно быть пустым"));
        this.reasonCode = requireNonBlank(reasonCode, "Код RefreshTokenValidationException не должен быть пустым");
    }

    /**
     * @return технический код причины ошибки
     */
    public String getReasonCode() {
        return reasonCode;
    }

    /**
     * Возвращает компактное диагностическое представление исключения.
     */
    @Override
    public String toString() {
        return "RefreshTokenValidationException{"
                + "reasonCode='" + reasonCode + '\''
                + ", message='" + getMessage() + '\''
                + '}';
    }

    /**
     * Проверяет, что обязательное текстовое значение не пустое.
     */
    private static String requireNonBlank(String value, String errorMessage) {
        String normalizedValue = value == null ? "" : value.trim();
        if (normalizedValue.isBlank()) {
            throw new IllegalArgumentException(errorMessage);
        }
        return normalizedValue;
    }
}
