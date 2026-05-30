package com.flexikanban.emailservice.grpc;

import com.flexikanban.emailservice.kafka.EmailKafkaProducer;
import com.flexikanban.emailservice.proto.EmailPayload2;
import com.flexikanban.emailservice.proto.SendEmailResponse;
import io.grpc.stub.StreamObserver;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Юнит-тесты gRPC facade поверх Kafka email producer.
 */
class GrpcEmailServiceTest {

    /**
     * Проверяет happy path gRPC отправки письма.
     */
    @Test
    void sendEmailReturnsSuccessResponseWhenProducerAcceptsMessage() {
        StubProducer producer = new StubProducer();
        GrpcEmailService service = new GrpcEmailService(producer);
        CapturingObserver observer = new CapturingObserver();
        EmailPayload2 request = EmailPayload2.newBuilder()
                .setTo("user@example.com")
                .setSubject("Subject")
                .setBody("Body")
                .build();

        service.sendEmail(request, observer);

        assertEquals(
                "user@example.com",
                producer.capturedTo,
                "input.to=user@example.com expected.producer.to=user@example.com actual.producer.to=%s".formatted(producer.capturedTo)
        );
        assertEquals(
                "Subject",
                producer.capturedSubject,
                "input.subject=Subject expected.producer.subject=Subject actual.producer.subject=%s".formatted(producer.capturedSubject)
        );
        assertEquals(
                "Body",
                producer.capturedBody,
                "input.body=Body expected.producer.body=Body actual.producer.body=%s".formatted(producer.capturedBody)
        );

        assertEquals(1, observer.onNextCount, "expected.onNextCount=1 actual.onNextCount=%d".formatted(observer.onNextCount));
        assertTrue(observer.completed, "expected.completed=true actual.completed=false");
        assertNull(observer.error, "expected.error=null actual.error=%s".formatted(observer.error));
        assertTrue(observer.response.getSuccess(), "expected.response.success=true actual.response.success=false");
        assertEquals(
                "Email sent successfully",
                observer.response.getMessage(),
                "expected.response.message='Email sent successfully' actual.response.message='%s'".formatted(observer.response.getMessage())
        );
    }

    /**
     * Проверяет трансляцию ошибок валидации в business failure response.
     */
    @Test
    void sendEmailReturnsValidationFailedResponseWhenProducerThrowsIllegalArgument() {
        StubProducer producer = new StubProducer();
        producer.failure = new IllegalArgumentException("Recipient email is required");
        GrpcEmailService service = new GrpcEmailService(producer);
        CapturingObserver observer = new CapturingObserver();

        service.sendEmail(
                EmailPayload2.newBuilder().setTo("bad").setSubject("Subject").setBody("Body").build(),
                observer
        );

        assertEquals(1, observer.onNextCount, "expected.onNextCount=1 actual.onNextCount=%d".formatted(observer.onNextCount));
        assertTrue(observer.completed, "expected.completed=true actual.completed=false");
        assertFalse(observer.response.getSuccess(), "expected.response.success=false actual.response.success=true");
        assertEquals(
                "Validation failed: Recipient email is required",
                observer.response.getMessage(),
                "expected.response.message='Validation failed: Recipient email is required' actual.response.message='%s'".formatted(observer.response.getMessage())
        );
    }

    /**
     * Проверяет трансляцию инфраструктурного сбоя в отрицательный gRPC response.
     */
    @Test
    void sendEmailReturnsFailedResponseWhenProducerThrowsUnexpectedException() {
        StubProducer producer = new StubProducer();
        producer.failure = new IllegalStateException("Kafka unavailable");
        GrpcEmailService service = new GrpcEmailService(producer);
        CapturingObserver observer = new CapturingObserver();

        service.sendEmail(
                EmailPayload2.newBuilder().setTo("user@example.com").setSubject("Subject").setBody("Body").build(),
                observer
        );

        assertEquals(1, observer.onNextCount, "expected.onNextCount=1 actual.onNextCount=%d".formatted(observer.onNextCount));
        assertTrue(observer.completed, "expected.completed=true actual.completed=false");
        assertFalse(observer.response.getSuccess(), "expected.response.success=false actual.response.success=true");
        assertEquals(
                "Failed: Kafka unavailable",
                observer.response.getMessage(),
                "expected.response.message='Failed: Kafka unavailable' actual.response.message='%s'".formatted(observer.response.getMessage())
        );
    }

    /**
     * Минимальная тестовая заглушка Kafka producer, сохраняющая полученные аргументы.
     */
    private static final class StubProducer extends EmailKafkaProducer {
        /**
         * Захваченный email получателя.
         */
        private String capturedTo;
        /**
         * Захваченная тема письма.
         */
        private String capturedSubject;
        /**
         * Захваченное тело письма.
         */
        private String capturedBody;
        /**
         * Исключение, которое заглушка должна выбросить при вызове.
         */
        private RuntimeException failure;

        /**
         * Создаёт заглушку без реальных Kafka-зависимостей.
         */
        private StubProducer() {
            super(null, null);
        }

        /**
         * Сохраняет входные аргументы и по необходимости выбрасывает тестовую ошибку.
         *
         * @param to      email получателя
         * @param subject тема письма
         * @param body    тело письма
         */
        @Override
        public void sendEmail(String to, String subject, String body) {
            this.capturedTo = to;
            this.capturedSubject = subject;
            this.capturedBody = body;
            if (failure != null) {
                throw failure;
            }
        }
    }

    /**
     * StreamObserver, который запоминает все признаки завершения gRPC-вызова.
     */
    private static final class CapturingObserver implements StreamObserver<SendEmailResponse> {
        /**
         * Количество вызовов {@link #onNext(SendEmailResponse)}.
         */
        private int onNextCount;
        /**
         * Полученный ответ сервиса.
         */
        private SendEmailResponse response;
        /**
         * Ошибка transport-level, если она произошла.
         */
        private Throwable error;
        /**
         * Признак штатного завершения stream.
         */
        private boolean completed;

        /**
         * Сохраняет полученный бизнес-ответ.
         *
         * @param value ответ сервиса
         */
        @Override
        public void onNext(SendEmailResponse value) {
            this.response = value;
            this.onNextCount++;
        }

        /**
         * Сохраняет ошибку transport-level.
         *
         * @param t ошибка gRPC вызова
         */
        @Override
        public void onError(Throwable t) {
            this.error = t;
        }

        /**
         * Помечает вызов как штатно завершённый.
         */
        @Override
        public void onCompleted() {
            this.completed = true;
        }
    }
}
