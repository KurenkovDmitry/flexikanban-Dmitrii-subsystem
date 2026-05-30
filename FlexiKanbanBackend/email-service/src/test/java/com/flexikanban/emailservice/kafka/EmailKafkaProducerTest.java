package com.flexikanban.emailservice.kafka;

import com.flexikanban.emailservice.service.EmailRequestValidator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.core.KafkaOperations;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Юнит-тесты Kafka producer для email-событий.
 */
@ExtendWith(MockitoExtension.class)
class EmailKafkaProducerTest {

    /**
     * Заглушка KafkaTemplate с транзакционной отправкой.
     */
    @Mock
    private KafkaTemplate<String, EmailKafkaProducer.EmailMessage> kafkaTemplate;
    /**
     * Заглушка transactional Kafka operations.
     */
    @Mock
    private KafkaOperations<String, EmailKafkaProducer.EmailMessage> operations;
    /**
     * Заглушка валидатора email payload.
     */
    @Mock
    private EmailRequestValidator emailRequestValidator;

    /**
     * Тестируемый Kafka producer.
     */
    private EmailKafkaProducer producer;

    /**
     * Создаёт producer и подставляет имя priority topic.
     */
    @BeforeEach
    void setUp() {
        producer = new EmailKafkaProducer(kafkaTemplate, emailRequestValidator);
        ReflectionTestUtils.setField(producer, "topic", "email-priority");
    }

    /**
     * Сбрасывает interrupted flag, чтобы тесты не влияли друг на друга.
     */
    @AfterEach
    void clearInterruptedFlag() {
        Thread.interrupted();
    }

    /**
     * Проверяет happy path: валидация и постановка события в Kafka.
     */
    @Test
    void sendEmailValidatesAndPublishesMessage() throws Exception {
        when(kafkaTemplate.executeInTransaction(any())).thenAnswer(invocation -> {
            @SuppressWarnings("unchecked")
            KafkaOperations.OperationsCallback<String, EmailKafkaProducer.EmailMessage, Void> callback =
                    invocation.getArgument(0);
            return callback.doInOperations(operations);
        });
        @SuppressWarnings("unchecked")
        SendResult<String, EmailKafkaProducer.EmailMessage> sendResult =
                (SendResult<String, EmailKafkaProducer.EmailMessage>) mock(SendResult.class);
        when(operations.send(eq("email-priority"), eq("to@example.com"), any(EmailKafkaProducer.EmailMessage.class)))
                .thenReturn(CompletableFuture.completedFuture(sendResult));

        producer.sendEmail("to@example.com", "Subject", "Body");

        verify(emailRequestValidator).validateForKafkaForwarding("to@example.com", "Subject", "Body");

        ArgumentCaptor<EmailKafkaProducer.EmailMessage> messageCaptor =
                ArgumentCaptor.forClass(EmailKafkaProducer.EmailMessage.class);
        verify(operations).send(eq("email-priority"), eq("to@example.com"), messageCaptor.capture());
        EmailKafkaProducer.EmailMessage message = messageCaptor.getValue();
        assertNotNull(message, "input.payload expected.kafkaMessage!=null actual.kafkaMessage=null");
        assertEquals(
                "to@example.com",
                message.getTo(),
                "input.to=to@example.com expected.message.to=to@example.com actual.message.to=%s".formatted(message.getTo())
        );
        assertEquals(
                "Subject",
                message.getSubject(),
                "input.subject=Subject expected.message.subject=Subject actual.message.subject=%s".formatted(message.getSubject())
        );
        assertEquals(
                "Body",
                message.getBody(),
                "input.body=Body expected.message.body=Body actual.message.body=%s".formatted(message.getBody())
        );
    }

    /**
     * Проверяет, что ошибка валидации останавливает публикацию до обращения к Kafka.
     */
    @Test
    void sendEmailPropagatesValidationFailureWithoutKafkaCalls() {
        IllegalArgumentException validationError = new IllegalArgumentException("Recipient email is required");
        org.mockito.Mockito.doThrow(validationError)
                .when(emailRequestValidator)
                .validateForKafkaForwarding("bad", "Subject", "Body");

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> producer.sendEmail("bad", "Subject", "Body")
        );
        assertEquals(
                "Recipient email is required",
                ex.getMessage(),
                "input.to=bad expected.message='Recipient email is required' actual.message='%s'".formatted(ex.getMessage())
        );
        verifyNoInteractions(kafkaTemplate);
        verifyNoInteractions(operations);
    }

    /**
     * Проверяет оборачивание broker failure в единый IllegalStateException.
     */
    @Test
    void sendEmailWrapsKafkaExecutionFailure() {
        when(kafkaTemplate.executeInTransaction(any())).thenAnswer(invocation -> {
            @SuppressWarnings("unchecked")
            KafkaOperations.OperationsCallback<String, EmailKafkaProducer.EmailMessage, Void> callback =
                    invocation.getArgument(0);
            return callback.doInOperations(operations);
        });
        CompletableFuture<SendResult<String, EmailKafkaProducer.EmailMessage>> failedFuture = new CompletableFuture<>();
        failedFuture.completeExceptionally(new RuntimeException("broker down"));
        when(operations.send(eq("email-priority"), eq("to@example.com"), any(EmailKafkaProducer.EmailMessage.class)))
                .thenReturn(failedFuture);

        IllegalStateException ex = assertThrows(
                IllegalStateException.class,
                () -> producer.sendEmail("to@example.com", "Subject", "Body")
        );
        assertEquals(
                "Kafka send failed",
                ex.getMessage(),
                "input.kafkaFailure=ExecutionException expected.message='Kafka send failed' actual.message='%s'".formatted(ex.getMessage())
        );
    }

    /**
     * Проверяет обработку timeout при ожидании broker ack.
     */
    @Test
    void sendEmailWrapsKafkaTimeoutFailure() {
        when(kafkaTemplate.executeInTransaction(any())).thenAnswer(invocation -> {
            @SuppressWarnings("unchecked")
            KafkaOperations.OperationsCallback<String, EmailKafkaProducer.EmailMessage, Void> callback =
                    invocation.getArgument(0);
            return callback.doInOperations(operations);
        });
        when(operations.send(eq("email-priority"), eq("to@example.com"), any(EmailKafkaProducer.EmailMessage.class)))
                .thenReturn(new TimeoutFuture());

        IllegalStateException ex = assertThrows(
                IllegalStateException.class,
                () -> producer.sendEmail("to@example.com", "Subject", "Body")
        );
        assertEquals(
                "Kafka send failed",
                ex.getMessage(),
                "input.kafkaFailure=TimeoutException expected.message='Kafka send failed' actual.message='%s'".formatted(ex.getMessage())
        );
    }

    /**
     * Проверяет корректную обработку interrupted-сценария и сохранение interrupted flag.
     */
    @Test
    void sendEmailWrapsInterruptedFailureAndSetsInterruptedFlag() {
        when(kafkaTemplate.executeInTransaction(any())).thenAnswer(invocation -> {
            @SuppressWarnings("unchecked")
            KafkaOperations.OperationsCallback<String, EmailKafkaProducer.EmailMessage, Void> callback =
                    invocation.getArgument(0);
            return callback.doInOperations(operations);
        });
        when(operations.send(eq("email-priority"), eq("to@example.com"), any(EmailKafkaProducer.EmailMessage.class)))
                .thenReturn(new InterruptedFuture());

        IllegalStateException ex = assertThrows(
                IllegalStateException.class,
                () -> producer.sendEmail("to@example.com", "Subject", "Body")
        );
        assertEquals(
                "Kafka send interrupted",
                ex.getMessage(),
                "input.kafkaFailure=InterruptedException expected.message='Kafka send interrupted' actual.message='%s'".formatted(ex.getMessage())
        );
        assertTrue(Thread.currentThread().isInterrupted(), "expected.currentThread.interrupted=true actual.currentThread.interrupted=false");
    }

    /**
     * Future-заглушка, имитирующая timeout получения Kafka ack.
     */
    private static final class TimeoutFuture extends CompletableFuture<SendResult<String, EmailKafkaProducer.EmailMessage>> {
        /**
         * Всегда выбрасывает timeout для проверки error handling.
         *
         * @param timeout время ожидания
         * @param unit    единица измерения времени
         * @return никогда не возвращает значение
         * @throws InterruptedException если поток был прерван
         * @throws ExecutionException   если future завершилась с ошибкой
         * @throws TimeoutException     всегда, в рамках этой заглушки
         */
        @Override
        public SendResult<String, EmailKafkaProducer.EmailMessage> get(long timeout, TimeUnit unit)
                throws InterruptedException, ExecutionException, TimeoutException {
            throw new TimeoutException("timed out");
        }
    }

    /**
     * Future-заглушка, имитирующая прерывание потока во время ожидания Kafka ack.
     */
    private static final class InterruptedFuture extends CompletableFuture<SendResult<String, EmailKafkaProducer.EmailMessage>> {
        /**
         * Всегда выбрасывает interrupted exception для проверки error handling.
         *
         * @param timeout время ожидания
         * @param unit    единица измерения времени
         * @return никогда не возвращает значение
         * @throws InterruptedException всегда, в рамках этой заглушки
         * @throws ExecutionException   если future завершилась с ошибкой
         * @throws TimeoutException     если ожидание истекло
         */
        @Override
        public SendResult<String, EmailKafkaProducer.EmailMessage> get(long timeout, TimeUnit unit)
                throws InterruptedException, ExecutionException, TimeoutException {
            throw new InterruptedException("interrupted");
        }
    }
}
