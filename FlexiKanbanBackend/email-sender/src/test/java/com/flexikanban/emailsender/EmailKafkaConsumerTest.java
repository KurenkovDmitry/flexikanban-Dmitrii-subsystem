package com.flexikanban.emailsender;

import com.flexikanban.emailsender.proto.EmailPayload2;
import com.flexikanban.emailsender.service.EmailService;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.support.Acknowledgment;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * Unit-тесты Kafka-консюмера email-sender.
 *
 * <p>Покрываем два типа входных сообщений:
 * JSON priority и protobuf internal.
 * Во всех сценариях отдельно проверяем,
 * вызывается ли {@link Acknowledgment#acknowledge()}.</p>
 */
@ExtendWith(MockitoExtension.class)
class EmailKafkaConsumerTest {

    /**
     * Мок сервисного слоя, через который выполняется фактическая отправка письма.
     */
    @Mock
    private EmailService emailService;

    /**
     * Мок ручного Kafka-acknowledgment.
     */
    @Mock
    private Acknowledgment acknowledgment;

    /**
     * Тестируемый консьюмер.
     */
    private EmailKafkaConsumer consumer;

    /**
     * Пересоздаёт консьюмера перед каждым тестом.
     */
    @BeforeEach
    void setUp() {
        consumer = new EmailKafkaConsumer(emailService);
    }

    /**
     * Проверяет, что валидный JSON payload приводит к отправке письма и ack offset'а.
     */
    @Test
    void listenPriorityAcknowledgesWhenJsonPayloadIsValid() throws Exception {
        // Собираем реалистичную Kafka-record с JSON body.
        ConsumerRecord<String, String> record = new ConsumerRecord<>(
                "email-priority",
                1,
                15L,
                "key",
                "{\"to\":\"user@example.com\",\"subject\":\"Subject\",\"body\":\"Body\"}"
        );

        consumer.listenPriority(record, acknowledgment);

        // При успешной обработке должен вызываться и сервис, и ручной ack.
        verify(emailService).sendEmail("user@example.com", "Subject", "Body", "email-priority");
        verify(acknowledgment).acknowledge();
    }

    /**
     * Проверяет, что невалидный JSON не подтверждает offset и не доходит до EmailService.
     */
    @Test
    void listenPriorityDoesNotAcknowledgeWhenJsonIsInvalid() {
        // Передаём intentionally broken JSON для проверки ветки десериализации.
        ConsumerRecord<String, String> record = new ConsumerRecord<>(
                "email-priority",
                1,
                16L,
                "key",
                "{invalid-json"
        );

        consumer.listenPriority(record, acknowledgment);

        verifyNoInteractions(emailService);
        verify(acknowledgment, never()).acknowledge();
    }

    /**
     * Проверяет, что при падении EmailService offset не подтверждается.
     */
    @Test
    void listenPriorityDoesNotAcknowledgeWhenEmailServiceFails() throws Exception {
        ConsumerRecord<String, String> record = new ConsumerRecord<>(
                "email-priority",
                1,
                17L,
                "key",
                "{\"to\":\"user@example.com\",\"subject\":\"Subject\",\"body\":\"Body\"}"
        );
        // Имитируем SMTP/сервисную ошибку после успешной десериализации JSON.
        doThrow(new RuntimeException("smtp down"))
                .when(emailService)
                .sendEmail("user@example.com", "Subject", "Body", "email-priority");

        consumer.listenPriority(record, acknowledgment);

        verify(acknowledgment, never()).acknowledge();
    }

    /**
     * Проверяет, что валидный protobuf payload успешно отправляется и подтверждается.
     */
    @Test
    void listenProtoAcknowledgesWhenPayloadIsValid() throws Exception {
        // Для protobuf listener'а payload уже готов и не требует JSON parsing.
        EmailPayload2 payload = EmailPayload2.newBuilder()
                .setTo("proto@example.com")
                .setSubject("Proto subject")
                .setBody("Proto body")
                .build();
        ConsumerRecord<String, EmailPayload2> record = new ConsumerRecord<>(
                "email-proto",
                0,
                4L,
                "proto-key",
                payload
        );

        consumer.listenProto(record, acknowledgment);

        verify(emailService).sendEmail("proto@example.com", "Proto subject", "Proto body", "email-proto");
        verify(acknowledgment).acknowledge();
    }

    /**
     * Проверяет, что падение EmailService в protobuf-ветке не подтверждает offset.
     */
    @Test
    void listenProtoDoesNotAcknowledgeWhenEmailServiceFails() throws Exception {
        EmailPayload2 payload = EmailPayload2.newBuilder()
                .setTo("proto@example.com")
                .setSubject("Proto subject")
                .setBody("Proto body")
                .build();
        ConsumerRecord<String, EmailPayload2> record = new ConsumerRecord<>(
                "email-proto",
                0,
                5L,
                "proto-key",
                payload
        );
        // Проверяем симметричное поведение protobuf listener'а при SMTP-ошибке.
        doThrow(new RuntimeException("smtp failed"))
                .when(emailService)
                .sendEmail("proto@example.com", "Proto subject", "Proto body", "email-proto");

        consumer.listenProto(record, acknowledgment);

        verify(acknowledgment, never()).acknowledge();
    }
}
