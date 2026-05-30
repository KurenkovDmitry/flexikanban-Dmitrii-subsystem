package com.flexikanban.emailsender.service;

import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.util.ReflectionTestUtils;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.List;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit-тесты сервиса отправки писем.
 *
 * <p>Тестируем три ключевых аспекта:
 * разбор конфигурации sender'ов, маршрутизацию по topic
 * и fallback-поведение при падении основного SMTP-аккаунта.</p>
 */
@ExtendWith(MockitoExtension.class)
class EmailServiceTest {

    /**
     * Мок sender'а для priority-маршрута.
     */
    @Mock
    private JavaMailSender priorityMailSender;

    /**
     * Мок sender'а для protobuf/default-маршрута.
     */
    @Mock
    private JavaMailSender protoMailSender;

    /**
     * Мок fallback sender'а на случай отказа основного.
     */
    @Mock
    private JavaMailSender fallbackMailSender;

    /**
     * MIME-сообщение, формируемое через priority sender.
     */
    private MimeMessage priorityMimeMessage;

    /**
     * MIME-сообщение, формируемое через proto sender.
     */
    private MimeMessage protoMimeMessage;

    /**
     * MIME-сообщение, формируемое через fallback sender.
     */
    private MimeMessage fallbackMimeMessage;

    /**
     * Подготавливает реальные MIME-объекты для всех mock sender'ов.
     */
    @BeforeEach
    void setUp() {
        Session session = Session.getInstance(new Properties());
        priorityMimeMessage = new MimeMessage(session);
        protoMimeMessage = new MimeMessage(session);
        fallbackMimeMessage = new MimeMessage(session);
    }

    /**
     * Проверяет, что полностью невалидная конфигурация аккаунтов отклоняется на старте.
     */
    @Test
    void constructorRejectsWhenNoValidAccountsConfigured() {
        IllegalStateException ex = assertThrows(
                IllegalStateException.class,
                () -> new EmailService(" ; malformed ; no-colon-entry ", 0, 1, "email-priority", "email-proto")
        );

        assertEquals(
                "No mail senders configured",
                ex.getMessage(),
                "input.accounts=' ; malformed ; no-colon-entry ' expected.message='No mail senders configured' actual.message='%s'".formatted(ex.getMessage())
        );
    }

    /**
     * Проверяет fallback на sender с индексом {@code 0}, если priority index некорректен.
     */
    @Test
    void constructorFallsBackToFirstSenderForInvalidPriorityIndex() {
        EmailService service = new EmailService(
                "first@example.com:pass1;second@example.com:pass2",
                99,
                1,
                "email-priority",
                "email-proto"
        );

        Object prioritySender = ReflectionTestUtils.getField(service, "prioritySender");
        Object protoSender = ReflectionTestUtils.getField(service, "protoSender");

        assertEquals(
                "first@example.com",
                configuredSenderEmail(prioritySender),
                "input.priorityIndex=99 expected.priority.email=first@example.com actual.priority.email=%s"
                        .formatted(configuredSenderEmail(prioritySender))
        );
        assertEquals(
                "second@example.com",
                configuredSenderEmail(protoSender),
                "input.protoIndex=1 expected.proto.email=second@example.com actual.proto.email=%s"
                        .formatted(configuredSenderEmail(protoSender))
        );
    }

    /**
     * Проверяет маршрутизацию priority topic на priority sender.
     */
    @Test
    void sendEmailRoutesPriorityTopicToPrioritySender() throws Exception {
        Object priorityConfigured = configuredSender(priorityMailSender, "priority@example.com");
        Object protoConfigured = configuredSender(protoMailSender, "proto@example.com");

        EmailService service = buildService(
                List.of(priorityConfigured, protoConfigured),
                priorityConfigured,
                protoConfigured
        );

        // Настраиваем mime message, который должен отправить priority sender.
        when(priorityMailSender.createMimeMessage()).thenReturn(priorityMimeMessage);

        service.sendEmail("user@example.com", "Subject", "<b>Body</b>", "email-priority");

        verify(priorityMailSender).send(priorityMimeMessage);
        verifyNoInteractions(protoMailSender);
    }

    /**
     * Проверяет, что неизвестный topic уходит в proto/default sender.
     */
    @Test
    void sendEmailUsesProtoSenderForUnknownTopic() throws Exception {
        Object priorityConfigured = configuredSender(priorityMailSender, "priority@example.com");
        Object protoConfigured = configuredSender(protoMailSender, "proto@example.com");

        EmailService service = buildService(
                List.of(priorityConfigured, protoConfigured),
                priorityConfigured,
                protoConfigured
        );

        // Неизвестный topic должен попасть в proto-route как в дефолтный маршрут.
        when(protoMailSender.createMimeMessage()).thenReturn(protoMimeMessage);

        service.sendEmail("user@example.com", "Subject", "Body", "unknown-topic");

        verify(protoMailSender).send(protoMimeMessage);
        verifyNoInteractions(priorityMailSender);
    }

    /**
     * Проверяет fallback на альтернативный sender после ошибки основного.
     */
    @Test
    void sendEmailFallsBackToAnotherSenderWhenPrimaryFails() throws Exception {
        Object priorityConfigured = configuredSender(priorityMailSender, "priority@example.com");
        Object fallbackConfigured = configuredSender(fallbackMailSender, "fallback@example.com");

        EmailService service = buildService(
                List.of(priorityConfigured, fallbackConfigured),
                priorityConfigured,
                fallbackConfigured
        );

        // Основной sender формирует message, но падает на стадии send.
        when(priorityMailSender.createMimeMessage()).thenReturn(priorityMimeMessage);
        doThrow(new RuntimeException("priority sender failed")).when(priorityMailSender).send(priorityMimeMessage);

        // Fallback sender должен подобрать собственный message и успешно отправить письмо.
        when(fallbackMailSender.createMimeMessage()).thenReturn(fallbackMimeMessage);

        service.sendEmail("user@example.com", "Subject", "Body", "email-priority");

        verify(priorityMailSender).send(priorityMimeMessage);
        verify(fallbackMailSender).send(fallbackMimeMessage);
    }

    /**
     * Проверяет, что ошибка пробрасывается наружу, если fallback sender отсутствует.
     */
    @Test
    void sendEmailPropagatesFailureWhenNoFallbackAvailable() throws Exception {
        Object priorityConfigured = configuredSender(priorityMailSender, "priority@example.com");
        EmailService service = buildService(
                List.of(priorityConfigured),
                priorityConfigured,
                priorityConfigured
        );

        // В сценарии с одним sender'ом сервису некуда переключиться после ошибки.
        when(priorityMailSender.createMimeMessage()).thenReturn(priorityMimeMessage);
        RuntimeException expected = new RuntimeException("smtp unavailable");
        doThrow(expected).when(priorityMailSender).send(priorityMimeMessage);

        RuntimeException ex = assertThrows(
                RuntimeException.class,
                () -> service.sendEmail("user@example.com", "Subject", "Body", "email-priority")
        );

        assertEquals(
                "smtp unavailable",
                ex.getMessage(),
                "input.primaryFailure='smtp unavailable' expected.thrown='smtp unavailable' actual.thrown='%s'".formatted(ex.getMessage())
        );
    }

    /**
     * Проверяет shortcut-метод без topic, который должен использовать proto-маршрут.
     */
    @Test
    void sendEmailWithoutTopicUsesProtoRouting() throws Exception {
        Object priorityConfigured = configuredSender(priorityMailSender, "priority@example.com");
        Object protoConfigured = configuredSender(protoMailSender, "proto@example.com");

        EmailService service = buildService(
                List.of(priorityConfigured, protoConfigured),
                priorityConfigured,
                protoConfigured
        );

        // Метод без явного topic должен делегировать в proto routing.
        when(protoMailSender.createMimeMessage()).thenReturn(protoMimeMessage);

        service.sendEmail("user@example.com", "Subject", "Body");

        verify(protoMailSender).send(protoMimeMessage);
        verifyNoInteractions(priorityMailSender);
    }

    /**
     * Создаёт тестовый экземпляр сервиса и подменяет sender-routing через reflection.
     *
     * @param senders полный список sender'ов для сервиса
     * @param priority sender, закреплённый за priority topic
     * @param proto sender, закреплённый за proto topic
     * @return подготовленный сервис
     */
    private EmailService buildService(List<Object> senders, Object priority, Object proto) {
        EmailService service = new EmailService(
                "bootstrap@example.com:password",
                0,
                1,
                "email-priority",
                "email-proto"
        );

        // Конструктор сервиса уже валидировал базовую конфигурацию.
        // Дальше подменяем routing-факты, чтобы точно контролировать сценарий теста.
        ReflectionTestUtils.setField(service, "mailSenders", Collections.unmodifiableList(senders));
        ReflectionTestUtils.setField(service, "prioritySender", priority);
        ReflectionTestUtils.setField(service, "protoSender", proto);
        ReflectionTestUtils.setField(service, "priorityTopic", "email-priority");
        ReflectionTestUtils.setField(service, "protoTopic", "email-proto");
        return service;
    }

    /**
     * Создаёт private record {@code ConfiguredMailSender} через reflection.
     *
     * @param sender mock SMTP sender
     * @param email email-адрес отправителя
     * @return экземпляр внутреннего record'а сервиса
     */
    private Object configuredSender(JavaMailSender sender, String email) {
        try {
            Class<?> senderClass = Class.forName("com.flexikanban.emailsender.service.EmailService$ConfiguredMailSender");
            Constructor<?> constructor = senderClass.getDeclaredConstructor(JavaMailSender.class, String.class);
            constructor.setAccessible(true);
            return constructor.newInstance(sender, email);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to create ConfiguredMailSender test fixture", e);
        }
    }

    /**
     * Читает email из private record {@code ConfiguredMailSender}.
     *
     * @param configuredSender объект внутреннего record'а
     * @return email-адрес отправителя
     */
    private String configuredSenderEmail(Object configuredSender) {
        try {
            Method emailMethod = configuredSender.getClass().getDeclaredMethod("email");
            emailMethod.setAccessible(true);
            return (String) emailMethod.invoke(configuredSender);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to read configured sender email", e);
        }
    }
}
