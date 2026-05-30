package com.flexikanban.emailservice.service;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Timer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * Юнит-тесты сервиса прямой SMTP-отправки.
 */
@ExtendWith(MockitoExtension.class)
class EmailServiceTest {

    /**
     * Заглушка JavaMail sender.
     */
    @Mock
    private JavaMailSender mailSender;
    /**
     * Заглушка счётчика успешных отправок.
     */
    @Mock
    private Counter emailCounter;
    /**
     * Заглушка таймера SMTP-операций.
     */
    @Mock
    private Timer emailTimer;

    /**
     * Тестируемый сервис.
     */
    @InjectMocks
    private EmailService emailService;

    /**
     * Подставляет технический email отправителя перед каждым тестом.
     */
    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(emailService, "fromEmail", "no-reply@flexikanban.local");
    }

    /**
     * Проверяет формирование письма, вызов mail sender и обновление метрик успеха.
     */
    @Test
    void sendEmailSendsMessageAndIncrementsMetrics() {
        emailService.sendEmail("user@example.com", "Hello", "Message body");

        // Захватываем фактическое письмо, чтобы проверить все поля после сборки.
        ArgumentCaptor<SimpleMailMessage> messageCaptor = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender).send(messageCaptor.capture());
        SimpleMailMessage message = messageCaptor.getValue();

        assertEquals(
                "no-reply@flexikanban.local",
                message.getFrom(),
                "input.fromEmail=no-reply@flexikanban.local expected.mail.from=no-reply@flexikanban.local actual.mail.from=%s".formatted(message.getFrom())
        );
        assertEquals(
                "user@example.com",
                message.getTo()[0],
                "input.to=user@example.com expected.mail.to=user@example.com actual.mail.to=%s".formatted(message.getTo()[0])
        );
        assertEquals(
                "Hello",
                message.getSubject(),
                "input.subject=Hello expected.mail.subject=Hello actual.mail.subject=%s".formatted(message.getSubject())
        );
        assertEquals(
                "Message body",
                message.getText(),
                "input.body=Message body expected.mail.text=Message body actual.mail.text=%s".formatted(message.getText())
        );

        verify(emailCounter).increment();
        verify(emailTimer, atLeastOnce()).record(anyLong(), any(TimeUnit.class));
    }

    /**
     * Проверяет, что SMTP-ошибка не съедается, а таймер всё равно закрывается.
     */
    @Test
    void sendEmailRethrowsWhenMailSenderFailsAndStillStopsTimer() {
        RuntimeException failure = new RuntimeException("SMTP unavailable");
        doThrow(failure).when(mailSender).send(any(SimpleMailMessage.class));

        RuntimeException ex = assertThrows(
                RuntimeException.class,
                () -> emailService.sendEmail("user@example.com", "Hello", "Body")
        );

        assertEquals(
                "SMTP unavailable",
                ex.getMessage(),
                "input.mailException='SMTP unavailable' expected.thrown='SMTP unavailable' actual.thrown='%s'".formatted(ex.getMessage())
        );
        verify(emailCounter, never()).increment();
        verify(emailTimer, atLeastOnce()).record(anyLong(), any(TimeUnit.class));
    }
}
