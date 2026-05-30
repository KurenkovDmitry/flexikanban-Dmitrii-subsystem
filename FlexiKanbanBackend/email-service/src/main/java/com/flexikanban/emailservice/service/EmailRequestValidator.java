package com.flexikanban.emailservice.service;

import jakarta.mail.internet.AddressException;
import jakarta.mail.internet.InternetAddress;
import org.springframework.stereotype.Component;

@Component
public class EmailRequestValidator {

    /**
     * Максимально допустимая длина темы письма.
     */
    private static final int MAX_SUBJECT_LENGTH = 255;
    /**
     * Максимально допустимая длина тела письма.
     */
    private static final int MAX_BODY_LENGTH = 20_000;

    /**
     * Проверяет payload перед постановкой письма в Kafka.
     *
     * @param to      email получателя
     * @param subject тема письма
     * @param body    тело письма
     */
    public void validateForKafkaForwarding(String to, String subject, String body) {
        if (isBlank(to)) {
            throw new IllegalArgumentException("Recipient email is required");
        }
        validateEmail(to);

        if (isBlank(subject)) {
            throw new IllegalArgumentException("Email subject is required");
        }
        if (subject.length() > MAX_SUBJECT_LENGTH) {
            throw new IllegalArgumentException("Email subject exceeds max length");
        }

        if (isBlank(body)) {
            throw new IllegalArgumentException("Email body is required");
        }
        if (body.length() > MAX_BODY_LENGTH) {
            throw new IllegalArgumentException("Email body exceeds max length");
        }
    }

    /**
     * Валидирует синтаксис email через Jakarta Mail parser.
     *
     * @param email email-адрес получателя
     */
    private void validateEmail(String email) {
        try {
            InternetAddress address = new InternetAddress(email);
            address.validate();
        } catch (AddressException e) {
            throw new IllegalArgumentException("Recipient email format is invalid", e);
        }
    }

    /**
     * Проверяет строку на {@code null}, пустоту и пробельное содержимое.
     *
     * @param value строка для проверки
     * @return {@code true}, если значение нельзя использовать как полезный input
     */
    private boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
