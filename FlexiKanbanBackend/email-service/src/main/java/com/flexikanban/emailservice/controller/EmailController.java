package com.flexikanban.emailservice.controller;

import com.flexikanban.emailservice.kafka.EmailKafkaProducer;
import com.flexikanban.emailservice.proto.EmailPayloadProto;
import com.flexikanban.emailservice.service.EmailService;

import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

/**
 * REST-контроллер для API email-отправки.
 *
 * Ожидает Protobuf-пакет в теле запроса,
 * десериализует его и передаёт в EmailService.
 */
@RestController
@RequestMapping("/api/email")
@RequiredArgsConstructor
public class EmailController {

    /**
     * Сервис прямой SMTP-отправки, который используется тестовым REST endpoint.
     */
    private final EmailService emailService;
    /**
     * Kafka-продюсер для приоритетной отправки писем через асинхронный пайплайн.
     */
    private final EmailKafkaProducer emailKafkaProducer;

    /**
     * Обрабатывает POST-запрос на отправку письма.
     *
     * @param protoPayload сериализованный EmailPayload (protobuf)
     * @return HTTP 200 если отправка успешна, 400 при ошибке разбора
     */
    @PostMapping("/send")
    public ResponseEntity<String> sendEmail(@RequestBody byte[] protoPayload) {
        try {
            // Тестовый REST endpoint принимает protobuf-пакет, чтобы не плодить отдельный DTO.
            EmailPayloadProto.EmailPayload payload = EmailPayloadProto.EmailPayload.parseFrom(protoPayload);
            emailService.sendEmail(payload.getTo(), payload.getSubject(), payload.getBody());
            return ResponseEntity.ok("Email sent");
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body("Invalid proto: " + e.getMessage());
        }
    }

    /**
     * Принимает JSON-запрос на приоритетную отправку письма через Kafka.
     *
     * @param payload произвольная map-представление JSON body
     * @return результат постановки сообщения в Kafka
     */
    @PostMapping(value = "/priority/send", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> sendPriorityEmail(@RequestBody Map<String, Object> payload) {
        try {
            String to = valueOf(payload.get("to"));
            String subject = valueOf(payload.get("subject"));
            String body = valueOf(payload.get("body"));
            emailKafkaProducer.sendEmail(to, subject, body);
            String topic = valueOf(emailKafkaProducer.getTopicName());
            if (topic.isBlank()) {
                // Возвращаем дефолтное имя, если topic не был задан конфигом.
                topic = "email-priority";
            }
            return ResponseEntity.ok(Map.of(
                    "status", "queued",
                    "delivery", "kafka-priority",
                    "message_id", UUID.randomUUID().toString(),
                    "topic", topic
            ));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * Нормализует входящее значение JSON-поля к непустой строке.
     *
     * @param value исходное значение поля
     * @return trimmed string либо пустая строка
     */
    private static String valueOf(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }
}
