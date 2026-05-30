package com.flexikanban.userservice.email;

/**
 * Исключение доменного уровня для ошибок доставки писем через внешний email-service.
 *
 * <p>Нужно, чтобы проблемы транспортного слоя и удаленного сервиса
 * не маскировались под бизнес-ошибки уровня регистрации пользователя.</p>
 */
public class EmailDeliveryException extends RuntimeException {

    /**
     * Создает исключение с понятным сообщением без вложенной причины.
     *
     * @param message человеко-читаемое описание ошибки доставки письма
     */
    public EmailDeliveryException(String message) {
        super(message);
    }

    /**
     * Создает исключение с сообщением и исходной причиной сбоя.
     *
     * @param message человеко-читаемое описание ошибки доставки письма
     * @param cause исходная причина сбоя транспортного слоя
     */
    public EmailDeliveryException(String message, Throwable cause) {
        super(message, cause);
    }
}
