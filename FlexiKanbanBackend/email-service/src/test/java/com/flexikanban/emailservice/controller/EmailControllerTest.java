package com.flexikanban.emailservice.controller;

import com.flexikanban.emailservice.kafka.EmailKafkaProducer;
import com.flexikanban.emailservice.proto.EmailPayloadProto;
import com.flexikanban.emailservice.service.EmailService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.ResponseEntity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Юнит-тесты REST-контроллера email-сервиса без поднятия MVC слоя.
 */
@ExtendWith(MockitoExtension.class)
class EmailControllerTest {

    /**
     * Заглушка прямого SMTP-сервиса.
     */
    @Mock
    private EmailService emailService;
    /**
     * Заглушка Kafka-продюсера для priority endpoint.
     */
    @Mock
    private EmailKafkaProducer emailKafkaProducer;

    /**
     * Проверяет happy path синхронного REST endpoint отправки письма.
     */
    @Test
    void sendEmailReturnsOkWhenPayloadValid() {
        EmailController controller = new EmailController(emailService, emailKafkaProducer);
        // Формируем payload ровно в том protobuf-формате, который ждёт контроллер.
        byte[] payload = EmailPayloadProto.EmailPayload.newBuilder()
                .setTo("user@example.com")
                .setSubject("Subject")
                .setBody("Body")
                .build()
                .toByteArray();

        ResponseEntity<String> response = controller.sendEmail(payload);

        assertEquals(
                200,
                response.getStatusCode().value(),
                "input.proto=valid expected.status=200 actual.status=%d".formatted(response.getStatusCode().value())
        );
        assertEquals(
                "Email sent",
                response.getBody(),
                "input.proto=valid expected.body='Email sent' actual.body='%s'".formatted(response.getBody())
        );
        verify(emailService).sendEmail("user@example.com", "Subject", "Body");
    }

    /**
     * Проверяет возврат 400 при невалидном protobuf payload.
     */
    @Test
    void sendEmailReturnsBadRequestWhenPayloadInvalidProto() {
        EmailController controller = new EmailController(emailService, emailKafkaProducer);
        byte[] payload = new byte[]{1, 2, 3, 4};

        ResponseEntity<String> response = controller.sendEmail(payload);

        assertEquals(
                400,
                response.getStatusCode().value(),
                "input.proto=invalid-bytes expected.status=400 actual.status=%d".formatted(response.getStatusCode().value())
        );
        assertTrue(
                response.getBody().startsWith("Invalid proto:"),
                "input.proto=invalid-bytes expected.bodyPrefix='Invalid proto:' actual.body='%s'".formatted(response.getBody())
        );
        verifyNoInteractions(emailService);
    }

    /**
     * Проверяет, что ошибка SMTP-сервиса пробрасывается в 400-ответ контроллера.
     */
    @Test
    void sendEmailReturnsBadRequestWhenServiceThrows() {
        EmailController controller = new EmailController(emailService, emailKafkaProducer);
        byte[] payload = EmailPayloadProto.EmailPayload.newBuilder()
                .setTo("user@example.com")
                .setSubject("Subject")
                .setBody("Body")
                .build()
                .toByteArray();
        doThrow(new IllegalStateException("SMTP unavailable"))
                .when(emailService)
                .sendEmail("user@example.com", "Subject", "Body");

        ResponseEntity<String> response = controller.sendEmail(payload);

        assertEquals(
                400,
                response.getStatusCode().value(),
                "input.serviceException='SMTP unavailable' expected.status=400 actual.status=%d".formatted(response.getStatusCode().value())
        );
        assertEquals(
                "Invalid proto: SMTP unavailable",
                response.getBody(),
                "input.serviceException='SMTP unavailable' expected.body='Invalid proto: SMTP unavailable' actual.body='%s'".formatted(response.getBody())
        );
    }

    /**
     * Проверяет постановку priority email в Kafka и формат успешного ответа.
     */
    @Test
    void sendPriorityEmailReturnsQueuedWhenPayloadValid() {
        EmailController controller = new EmailController(emailService, emailKafkaProducer);
        when(emailKafkaProducer.getTopicName()).thenReturn("email-priority");

        ResponseEntity<?> response = controller.sendPriorityEmail(java.util.Map.of(
                "to", "user@example.com",
                "subject", "Subject",
                "body", "Body"
        ));

        assertEquals(200, response.getStatusCode().value(),
                "input.priorityPayload=valid expected.status=200 actual.status=%d".formatted(response.getStatusCode().value()));
        @SuppressWarnings("unchecked")
        java.util.Map<String, Object> body = assertInstanceOf(java.util.Map.class, response.getBody());
        assertEquals("queued", body.get("status"),
                "expected.status=queued actual.status=%s".formatted(body.get("status")));
        assertEquals("email-priority", body.get("topic"),
                "expected.topic=email-priority actual.topic=%s".formatted(body.get("topic")));
        verify(emailKafkaProducer).sendEmail("user@example.com", "Subject", "Body");
    }

    /**
     * Проверяет преобразование Kafka-сбоя в HTTP 502.
     */
    @Test
    void sendPriorityEmailReturnsBadGatewayWhenKafkaFails() {
        EmailController controller = new EmailController(emailService, emailKafkaProducer);
        doThrow(new IllegalStateException("Kafka send failed"))
                .when(emailKafkaProducer)
                .sendEmail("user@example.com", "Subject", "Body");

        ResponseEntity<?> response = controller.sendPriorityEmail(java.util.Map.of(
                "to", "user@example.com",
                "subject", "Subject",
                "body", "Body"
        ));

        assertEquals(502, response.getStatusCode().value(),
                "input.kafkaFailure expected.status=502 actual.status=%d".formatted(response.getStatusCode().value()));
        @SuppressWarnings("unchecked")
        java.util.Map<String, Object> body = assertInstanceOf(java.util.Map.class, response.getBody());
        assertEquals("Kafka send failed", body.get("error"),
                "expected.error='Kafka send failed' actual.error=%s".formatted(body.get("error")));
    }
}
