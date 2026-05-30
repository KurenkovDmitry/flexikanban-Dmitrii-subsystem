package com.flexikanban.emailservice.kafka;

import com.flexikanban.emailservice.service.EmailRequestValidator;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Сервис для публикации сообщений в Kafka-топик для отправки писем.
 * <p>
 * Использует {@link KafkaTemplate} для отправки сообщений типа {@link EmailMessage}.
 * </p>
 */
@Service
@RequiredArgsConstructor
public class EmailKafkaProducer {

    /**
     * KafkaTemplate для отправки сообщений с ключом типа String и значением типа {@link EmailMessage}.
     */
    private final KafkaTemplate<String, EmailMessage> kafkaTemplate;
    /**
     * Валидатор payload перед постановкой письма в Kafka.
     */
    private final EmailRequestValidator emailRequestValidator;

    /**
     * Название Kafka-топика, в который будут публиковаться сообщения.
     */
    @Value("${app.kafka.topics.priority.name:email-priority}")
    private String topic;

    /**
     * Вложенный класс, представляющий сообщение для отправки письма.
     */
    @Data
    @AllArgsConstructor
    @NoArgsConstructor
    public static class EmailMessage {
        /**
         * Email получателя.
         */
        private String to;
        /**
         * Тема письма.
         */
        private String subject;
        /**
         * Тело письма.
         */
        private String body;
    }

    /**
     * Публикует сообщение в Kafka-топик для отправки письма.
     *
     * @param to      адрес получателя письма
     * @param subject тема письма
     * @param body    содержимое письма
     */
    public void sendEmail(String to, String subject, String body) {
        emailRequestValidator.validateForKafkaForwarding(to, subject, body);
        EmailMessage message = new EmailMessage(to, subject, body);
        kafkaTemplate.executeInTransaction(operations -> {
            try {
                // Дожидаемся broker ack, чтобы REST/gRPC слой получил честный результат постановки.
                operations.send(topic, to, message).get(10, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Kafka send interrupted", e);
            } catch (ExecutionException | TimeoutException e) {
                throw new IllegalStateException("Kafka send failed", e);
            }
            return null;
        });
    }

    /**
     * Возвращает активное имя priority topic, чтобы REST API мог отразить его в ответе.
     *
     * @return имя Kafka topic для приоритетных писем
     */
    public String getTopicName() {
        return topic;
    }
}
