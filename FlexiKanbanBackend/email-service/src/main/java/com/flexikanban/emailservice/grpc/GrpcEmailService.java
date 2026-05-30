package com.flexikanban.emailservice.grpc;

import com.flexikanban.emailservice.proto.EmailServiceGrpc;
import com.flexikanban.emailservice.proto.EmailPayload2;
import com.flexikanban.emailservice.proto.SendEmailResponse;
import io.grpc.stub.StreamObserver;
import lombok.extern.slf4j.Slf4j;
import lombok.RequiredArgsConstructor;
import net.devh.boot.grpc.server.service.GrpcService;
import com.flexikanban.emailservice.kafka.EmailKafkaProducer;

/**
 * gRPC-сервис для отправки электронных писем.
 * <p>
 * Расширяет {@link EmailServiceGrpc.EmailServiceImplBase} и реализует метод {@code sendEmail},
 * который получает запрос с данными письма и публикует его через {@link EmailKafkaProducer}.
 * </p>
 */
@Slf4j
@GrpcService
@RequiredArgsConstructor
public class GrpcEmailService extends EmailServiceGrpc.EmailServiceImplBase {
    /**
     * Продюсер Kafka для отправки сообщений с письмами.
     */
    private final EmailKafkaProducer emailKafkaProducer;

    /**
     * Обрабатывает gRPC-запрос на отправку письма.
     * <p>
     * Метод получает {@link EmailPayload2} с информацией о письме, публикует его в Kafka
     * через {@link EmailKafkaProducer} и возвращает {@link SendEmailResponse} с результатом.
     * </p>
     *
     * @param request          объект запроса с полями:
     *                         <ul>
     *                             <li>{@code to} - адрес получателя</li>
     *                             <li>{@code subject} - тема письма</li>
     *                             <li>{@code body} - тело письма</li>
     *                         </ul>
     * @param responseObserver объект для отправки ответа клиенту
     */
    @Override
    public void sendEmail(EmailPayload2 request, StreamObserver<SendEmailResponse> responseObserver) {
        try {
            emailKafkaProducer.sendEmail(request.getTo(), request.getSubject(), request.getBody());
            log.info("Email event accepted for Kafka forwarding: to={}", request.getTo());
            // gRPC-контракт всегда завершаем успешным transport-level ответом с прикладным флагом success.
            SendEmailResponse response = SendEmailResponse.newBuilder()
                    .setSuccess(true)
                    .setMessage("Email sent successfully")
                    .build();
            responseObserver.onNext(response);
            responseObserver.onCompleted();
        } catch (IllegalArgumentException e) {
            log.warn("Email validation failed for to={}: {}", request.getTo(), e.getMessage());
            // Ошибку валидации возвращаем как business failure, не разрывая gRPC stream exception-ом.
            SendEmailResponse response = SendEmailResponse.newBuilder()
                    .setSuccess(false)
                    .setMessage("Validation failed: " + e.getMessage())
                    .build();
            responseObserver.onNext(response);
            responseObserver.onCompleted();
        } catch (Exception e) {
            log.error("Email forwarding failed for to={}", request.getTo(), e);
            SendEmailResponse response = SendEmailResponse.newBuilder()
                    .setSuccess(false)
                    .setMessage("Failed: " + e.getMessage())
                    .build();
            responseObserver.onNext(response);
            responseObserver.onCompleted();
        }
    }
}
