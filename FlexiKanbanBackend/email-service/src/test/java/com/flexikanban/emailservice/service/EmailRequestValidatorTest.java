package com.flexikanban.emailservice.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Юнит-тесты валидатора email payload перед отправкой в Kafka.
 */
class EmailRequestValidatorTest {

    /**
     * Тестируемый валидатор.
     */
    private final EmailRequestValidator validator = new EmailRequestValidator();

    /**
     * Проверяет, что валидный payload проходит без исключений.
     */
    @Test
    void validateForKafkaForwardingAcceptsValidPayload() {
        assertDoesNotThrow(
                () -> validator.validateForKafkaForwarding("user@example.com", "Subject", "Body"),
                "input.to=user@example.com expected.valid=true actual.valid=false"
        );
    }

    /**
     * Проверяет поддержку alias-email и unicode содержимого.
     */
    @Test
    void validateForKafkaForwardingAcceptsPlusAliasAndUnicodeBody() {
        assertDoesNotThrow(
                () -> validator.validateForKafkaForwarding("user.name+tag@example.com", "Тема", "Привет, мир 👋"),
                "input.to=user.name+tag@example.com expected.valid=true actual.valid=false"
        );
    }

    /**
     * Проверяет запрет на отсутствие адреса получателя.
     */
    @Test
    void validateForKafkaForwardingRejectsMissingRecipient() {
        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> validator.validateForKafkaForwarding(null, "Subject", "Body")
        );
        assertEquals(
                "Recipient email is required",
                ex.getMessage(),
                "input.to=null expected.message='Recipient email is required' actual.message='%s'".formatted(ex.getMessage())
        );
    }

    /**
     * Проверяет запрет на пробельный адрес получателя.
     */
    @Test
    void validateForKafkaForwardingRejectsBlankRecipient() {
        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> validator.validateForKafkaForwarding("   ", "Subject", "Body")
        );
        assertEquals(
                "Recipient email is required",
                ex.getMessage(),
                "input.to='   ' expected.message='Recipient email is required' actual.message='%s'".formatted(ex.getMessage())
        );
    }

    /**
     * Проверяет синтаксическую валидацию email-адреса.
     */
    @Test
    void validateForKafkaForwardingRejectsInvalidRecipientFormat() {
        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> validator.validateForKafkaForwarding("invalid-email", "Subject", "Body")
        );
        assertEquals(
                "Recipient email format is invalid",
                ex.getMessage(),
                "input.to=invalid-email expected.message='Recipient email format is invalid' actual.message='%s'".formatted(ex.getMessage())
        );
    }

    /**
     * Проверяет обязательность темы письма.
     */
    @Test
    void validateForKafkaForwardingRejectsMissingSubject() {
        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> validator.validateForKafkaForwarding("user@example.com", null, "Body")
        );
        assertEquals(
                "Email subject is required",
                ex.getMessage(),
                "input.subject=null expected.message='Email subject is required' actual.message='%s'".formatted(ex.getMessage())
        );
    }

    /**
     * Проверяет запрет на пустую тему письма.
     */
    @Test
    void validateForKafkaForwardingRejectsBlankSubject() {
        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> validator.validateForKafkaForwarding("user@example.com", "   ", "Body")
        );
        assertEquals(
                "Email subject is required",
                ex.getMessage(),
                "input.subject='   ' expected.message='Email subject is required' actual.message='%s'".formatted(ex.getMessage())
        );
    }

    /**
     * Проверяет граничное значение допустимой длины темы.
     */
    @Test
    void validateForKafkaForwardingAcceptsSubjectAtMaxLength() {
        String subject = "S".repeat(255);
        assertDoesNotThrow(
                () -> validator.validateForKafkaForwarding("user@example.com", subject, "Body"),
                "input.subject.length=255 expected.valid=true actual.valid=false"
        );
    }

    /**
     * Проверяет превышение лимита длины темы.
     */
    @Test
    void validateForKafkaForwardingRejectsSubjectOverMaxLength() {
        String subject = "S".repeat(256);
        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> validator.validateForKafkaForwarding("user@example.com", subject, "Body")
        );
        assertEquals(
                "Email subject exceeds max length",
                ex.getMessage(),
                "input.subject.length=256 expected.message='Email subject exceeds max length' actual.message='%s'".formatted(ex.getMessage())
        );
    }

    /**
     * Проверяет обязательность тела письма.
     */
    @Test
    void validateForKafkaForwardingRejectsMissingBody() {
        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> validator.validateForKafkaForwarding("user@example.com", "Subject", null)
        );
        assertEquals(
                "Email body is required",
                ex.getMessage(),
                "input.body=null expected.message='Email body is required' actual.message='%s'".formatted(ex.getMessage())
        );
    }

    /**
     * Проверяет запрет на пробельное тело письма.
     */
    @Test
    void validateForKafkaForwardingRejectsBlankBody() {
        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> validator.validateForKafkaForwarding("user@example.com", "Subject", "   ")
        );
        assertEquals(
                "Email body is required",
                ex.getMessage(),
                "input.body='   ' expected.message='Email body is required' actual.message='%s'".formatted(ex.getMessage())
        );
    }

    /**
     * Проверяет граничное значение допустимой длины тела письма.
     */
    @Test
    void validateForKafkaForwardingAcceptsBodyAtMaxLength() {
        String body = "B".repeat(20_000);
        assertDoesNotThrow(
                () -> validator.validateForKafkaForwarding("user@example.com", "Subject", body),
                "input.body.length=20000 expected.valid=true actual.valid=false"
        );
    }

    /**
     * Проверяет превышение лимита длины тела письма.
     */
    @Test
    void validateForKafkaForwardingRejectsBodyOverMaxLength() {
        String body = "B".repeat(20_001);
        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> validator.validateForKafkaForwarding("user@example.com", "Subject", body)
        );
        assertEquals(
                "Email body exceeds max length",
                ex.getMessage(),
                "input.body.length=20001 expected.message='Email body exceeds max length' actual.message='%s'".formatted(ex.getMessage())
        );
    }
}
