package com.flexikanban.emailsender;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.flexikanban.emailsender.service.EmailService;
import com.flexikanban.emailsender.proto.EmailPayload2;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.RequiredArgsConstructor;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Component;

/**
 * Kafka-консюмер, принимающий задания на отправку писем.
 *
 * <p>Сервис поддерживает два независимых канала доставки:
 * JSON для priority-писем и Protobuf для внутреннего системного потока.
 * Оба потока сходятся в единый {@link EmailService}, но имеют разные listener factory
 * и разные контракты сериализации.</p>
 */
@Component
@RequiredArgsConstructor
public class EmailKafkaConsumer {

    /**
     * Сервисный слой, который выбирает SMTP-аккаунт и отправляет письмо.
     */
    private final EmailService emailService;

    /**
     * JSON-mapper для priority-сообщений.
     *
     * <p>Здесь достаточно локального {@link ObjectMapper},
     * потому что контракт сообщения маленький и не требует сложной глобальной настройки.</p>
     */
    private final ObjectMapper objectMapper = new ObjectMapper();

    /**
     * Логгер для ошибок обработки Kafka-сообщений.
     */
    private static final Logger logger = LoggerFactory.getLogger(EmailKafkaConsumer.class);

    /**
     * Обрабатывает JSON-сообщения из priority-топика.
     *
     * <p>Смещение подтверждается только после успешной десериализации
     * и успешной отправки письма. Если любой из шагов падает,
     * ack не вызывается и сообщение остаётся доступным для повторной обработки.</p>
     *
     * @param record запись Kafka с JSON сообщением
     * @param ack    объект для ручного подтверждения
     */
    @KafkaListener(
            topics = "${app.kafka.topics.priority.name:email-priority}",
            containerFactory = "jsonKafkaListenerContainerFactory"
    )
    public void listenPriority(ConsumerRecord<String, String> record, Acknowledgment ack) {
        try {
            // Преобразуем сырой JSON в доменный DTO для дальнейшей отправки.
            EmailMessage msg = objectMapper.readValue(record.value(), EmailMessage.class);

            // Передаём письмо в единый сервисный слой с указанием исходного топика.
            emailService.sendEmail(msg.getTo(), msg.getSubject(), msg.getBody(), record.topic());

            // Подтверждаем offset только после полной успешной обработки.
            ack.acknowledge();
        } catch (Exception e) {
            logger.error(
                    "Error processing priority message topic={} partition={} offset={}",
                    record.topic(),
                    record.partition(),
                    record.offset(),
                    e
            );
        }
    }

    /**
     * Обрабатывает Protobuf-сообщения из внутреннего топика.
     *
     * <p>В этой ветке десериализация уже сделана Kafka-container factory,
     * поэтому обработчику остаётся только передать payload в сервисный слой
     * и подтвердить offset после успешного завершения.</p>
     *
     * @param record запись Kafka с Protobuf сообщением
     * @param ack    объект для ручного подтверждения
     */
    @KafkaListener(
            topics = "${app.kafka.topics.proto.name:email-proto}",
            containerFactory = "protoKafkaListenerContainerFactory"
    )
    public void listenProto(ConsumerRecord<String, EmailPayload2> record, Acknowledgment ack) {
        try {
            // Получаем уже десериализованный Protobuf payload.
            EmailPayload2 payload = record.value();

            // Для маршрутизации SMTP-аккаунта снова передаём исходный Kafka topic.
            emailService.sendEmail(payload.getTo(), payload.getSubject(), payload.getBody(), record.topic());

            // Ack только после успешной отправки.
            ack.acknowledge();
        } catch (Exception e) {
            logger.error(
                    "Error processing proto message topic={} partition={} offset={}",
                    record.topic(),
                    record.partition(),
                    record.offset(),
                    e
            );
        }
    }

    /**
     * DTO JSON-сообщения из priority Kafka-топика.
     *
     * <p>Нужен только на границе десериализации
     * и не содержит дополнительной бизнес-логики.</p>
     */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class EmailMessage {

        /**
         * Адрес получателя письма.
         */
        private String to;

        /**
         * Тема письма.
         */
        private String subject;

        /**
         * HTML- или text-body письма.
         */
        private String body;
    }
}
