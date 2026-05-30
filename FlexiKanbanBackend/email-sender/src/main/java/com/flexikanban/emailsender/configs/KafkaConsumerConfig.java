package com.flexikanban.emailsender.configs;

import com.flexikanban.emailsender.proto.EmailPayload2;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.AsyncTaskExecutor;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.listener.ContainerProperties;

import java.util.HashMap;
import java.util.Map;

/**
 * Конфигурация Kafka consumer factory и listener container factory для email-sender.
 *
 * <p>Сервис читает два независимых потока:
 * JSON priority и Protobuf internal.
 * Для каждого потока настраиваются свои group id, concurrency и executor,
 * но общая модель обработки остаётся одинаковой: manual ack и read_committed.</p>
 */
@Configuration
public class KafkaConsumerConfig {

    /**
     * Executor для priority listener'а.
     */
    private final AsyncTaskExecutor priorityExecutor;

    /**
     * Executor для protobuf listener'а.
     */
    private final AsyncTaskExecutor protoExecutor;

    /**
     * Сохраняет executor'ы, которые будут привязаны к listener container factory.
     *
     * @param priorityExecutor executor для priority listener'а
     * @param protoExecutor executor для protobuf listener'а
     */
    public KafkaConsumerConfig(@Qualifier("priorityExecutor") AsyncTaskExecutor priorityExecutor,
                               @Qualifier("protoExecutor") AsyncTaskExecutor protoExecutor) {
        this.priorityExecutor = priorityExecutor;
        this.protoExecutor = protoExecutor;
    }

    /**
     * Адреса Kafka bootstrap servers.
     */
    @Value("${spring.kafka.bootstrap-servers}")
    private String bootstrapServers;

    /**
     * URL schema registry для protobuf-десериализации.
     */
    @Value("${spring.kafka.properties.schema.registry.url}")
    private String schemaRegistryUrl;

    /**
     * Group id JSON priority listener'а.
     */
    @Value("${app.kafka.consumer.priority-group-id:email-sender-group-priority}")
    private String priorityGroupId;

    /**
     * Group id protobuf listener'а.
     */
    @Value("${app.kafka.consumer.proto-group-id:email-sender-group-proto}")
    private String protoGroupId;

    /**
     * Concurrency JSON priority listener'а.
     */
    @Value("${app.kafka.consumer.priority-concurrency:1}")
    private int priorityConcurrency;

    /**
     * Concurrency protobuf listener'а.
     */
    @Value("${app.kafka.consumer.proto-concurrency:1}")
    private int protoConcurrency;

    /**
     * Ограничение числа записей за один poll.
     */
    @Value("${app.kafka.consumer.max-poll-records:5}")
    private int maxPollRecords;

    /**
     * Создаёт consumer factory для JSON priority-сообщений.
     *
     * @return {@link ConsumerFactory} для строкового payload
     */
    @Bean
    public ConsumerFactory<String, String> jsonConsumerFactory() {
        Map<String, Object> props = new HashMap<>();

        // Базовые параметры подключения и консистентности Kafka consumer'а.
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
        props.put(ConsumerConfig.GROUP_ID_CONFIG, priorityGroupId);
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        props.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false);
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        props.put(ConsumerConfig.MAX_POLL_RECORDS_CONFIG, maxPollRecords);
        props.put(ConsumerConfig.ISOLATION_LEVEL_CONFIG, "read_committed");

        return new DefaultKafkaConsumerFactory<>(props);
    }

    /**
     * Создаёт listener container factory для JSON priority-потока.
     *
     * @return {@link ConcurrentKafkaListenerContainerFactory} для строкового payload
     */
    @Bean
    public ConcurrentKafkaListenerContainerFactory<String, String> jsonKafkaListenerContainerFactory() {
        ConcurrentKafkaListenerContainerFactory<String, String> factory =
                new ConcurrentKafkaListenerContainerFactory<>();
        factory.setConsumerFactory(jsonConsumerFactory());

        // Ack делается вручную в listener'е только после успешной обработки сообщения.
        factory.getContainerProperties().setAckMode(ContainerProperties.AckMode.MANUAL);
        factory.getContainerProperties().setListenerTaskExecutor(priorityExecutor);
        factory.setConcurrency(priorityConcurrency);
        return factory;
    }

    /**
     * Создаёт consumer factory для protobuf-сообщений.
     *
     * @return {@link ConsumerFactory} для payload типа {@link EmailPayload2}
     */
    @Bean
    public ConsumerFactory<String, EmailPayload2> protoConsumerFactory() {
        Map<String, Object> props = new HashMap<>();

        // Базовые параметры Kafka совпадают с JSON-веткой, меняется только десериализация значения.
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
        props.put(ConsumerConfig.GROUP_ID_CONFIG, protoGroupId);
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG,
                io.confluent.kafka.serializers.protobuf.KafkaProtobufDeserializer.class);
        props.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false);
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        props.put(ConsumerConfig.MAX_POLL_RECORDS_CONFIG, maxPollRecords);
        props.put(ConsumerConfig.ISOLATION_LEVEL_CONFIG, "read_committed");

        // Schema Registry нужен десериализатору Confluent для чтения Protobuf payload.
        props.put("schema.registry.url", schemaRegistryUrl);

        // Указываем конкретный generated-class, чтобы consumer возвращал типизированный payload.
        props.put("specific.protobuf.value.type", EmailPayload2.class.getName());
        return new DefaultKafkaConsumerFactory<>(props);
    }

    /**
     * Создаёт listener container factory для protobuf-потока.
     *
     * @return {@link ConcurrentKafkaListenerContainerFactory} для payload типа {@link EmailPayload2}
     */
    @Bean
    public ConcurrentKafkaListenerContainerFactory<String, EmailPayload2> protoKafkaListenerContainerFactory() {
        ConcurrentKafkaListenerContainerFactory<String, EmailPayload2> factory =
                new ConcurrentKafkaListenerContainerFactory<>();
        factory.setConsumerFactory(protoConsumerFactory());

        // Offset подтверждается вручную после вызова EmailService.
        factory.getContainerProperties().setAckMode(ContainerProperties.AckMode.MANUAL);
        factory.getContainerProperties().setListenerTaskExecutor(protoExecutor);
        factory.setConcurrency(protoConcurrency);
        return factory;
    }
}
