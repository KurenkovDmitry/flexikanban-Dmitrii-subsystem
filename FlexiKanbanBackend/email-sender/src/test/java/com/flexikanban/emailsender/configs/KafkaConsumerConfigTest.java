package com.flexikanban.emailsender.configs;

import com.flexikanban.emailsender.proto.EmailPayload2;
import io.confluent.kafka.serializers.protobuf.KafkaProtobufDeserializer;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.listener.ContainerProperties;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Unit-тесты конфигурации Kafka consumer'ов email-sender.
 *
 * <p>Проверяем и low-level свойства consumer factory,
 * и high-level настройки listener container factory:
 * ack mode, concurrency и привязку executor'ов.</p>
 */
class KafkaConsumerConfigTest {

    /**
     * Тестовый executor для priority listener'а.
     */
    private ThreadPoolTaskExecutor priorityExecutor;

    /**
     * Тестовый executor для protobuf listener'а.
     */
    private ThreadPoolTaskExecutor protoExecutor;

    /**
     * Тестируемая конфигурация consumer factory.
     */
    private KafkaConsumerConfig config;

    /**
     * Создаёт тестовые executor'ы и подставляет конфигурационные значения через reflection.
     */
    @BeforeEach
    void setUp() {
        priorityExecutor = new ThreadPoolTaskExecutor();
        priorityExecutor.setCorePoolSize(1);
        priorityExecutor.setThreadNamePrefix("test-priority-");
        priorityExecutor.initialize();

        protoExecutor = new ThreadPoolTaskExecutor();
        protoExecutor.setCorePoolSize(1);
        protoExecutor.setThreadNamePrefix("test-proto-");
        protoExecutor.initialize();

        config = new KafkaConsumerConfig(priorityExecutor, protoExecutor);

        // Подставляем свойства напрямую, чтобы тест не зависел от Spring Environment.
        ReflectionTestUtils.setField(config, "bootstrapServers", "kafka:9092");
        ReflectionTestUtils.setField(config, "schemaRegistryUrl", "http://schema-registry:8081");
        ReflectionTestUtils.setField(config, "priorityGroupId", "priority-group");
        ReflectionTestUtils.setField(config, "protoGroupId", "proto-group");
        ReflectionTestUtils.setField(config, "priorityConcurrency", 3);
        ReflectionTestUtils.setField(config, "protoConcurrency", 2);
        ReflectionTestUtils.setField(config, "maxPollRecords", 15);
    }

    /**
     * Останавливает тестовые executor'ы после каждого сценария.
     */
    @AfterEach
    void tearDown() {
        priorityExecutor.shutdown();
        protoExecutor.shutdown();
    }

    /**
     * Проверяет базовые Kafka-свойства JSON consumer factory.
     */
    @Test
    void jsonConsumerFactoryContainsExpectedProperties() {
        DefaultKafkaConsumerFactory<String, String> factory =
                (DefaultKafkaConsumerFactory<String, String>) config.jsonConsumerFactory();

        // Забираем внутреннюю карту настроек и сравниваем её с ожидаемым контрактом.
        Map<String, Object> props = factory.getConfigurationProperties();

        assertEquals("kafka:9092", props.get(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG));
        assertEquals("priority-group", props.get(ConsumerConfig.GROUP_ID_CONFIG));
        assertEquals(StringDeserializer.class, props.get(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG));
        assertEquals(StringDeserializer.class, props.get(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG));
        assertEquals(false, props.get(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG));
        assertEquals("earliest", props.get(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG));
        assertEquals(15, props.get(ConsumerConfig.MAX_POLL_RECORDS_CONFIG));
        assertEquals("read_committed", props.get(ConsumerConfig.ISOLATION_LEVEL_CONFIG));
    }

    /**
     * Проверяет базовые Kafka-свойства protobuf consumer factory.
     */
    @Test
    void protoConsumerFactoryContainsExpectedProperties() {
        DefaultKafkaConsumerFactory<String, EmailPayload2> factory =
                (DefaultKafkaConsumerFactory<String, EmailPayload2>) config.protoConsumerFactory();

        // В protobuf-ветке дополнительно проверяем deserializer и schema registry.
        Map<String, Object> props = factory.getConfigurationProperties();

        assertEquals("kafka:9092", props.get(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG));
        assertEquals("proto-group", props.get(ConsumerConfig.GROUP_ID_CONFIG));
        assertEquals(StringDeserializer.class, props.get(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG));
        assertEquals(KafkaProtobufDeserializer.class, props.get(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG));
        assertEquals("http://schema-registry:8081", props.get("schema.registry.url"));
        assertEquals(EmailPayload2.class.getName(), props.get("specific.protobuf.value.type"));
    }

    /**
     * Проверяет настройки JSON listener container factory.
     */
    @Test
    void jsonKafkaListenerContainerFactoryAppliesAckModeConcurrencyAndExecutor() {
        ConcurrentKafkaListenerContainerFactory<String, String> factory = config.jsonKafkaListenerContainerFactory();

        // Читаем приватное поле concurrency, потому что публичного getter у фабрики нет.
        Integer concurrency = (Integer) ReflectionTestUtils.getField(factory, "concurrency");

        assertEquals(3, concurrency, "expected.concurrency=3 actual.concurrency=%s".formatted(concurrency));
        assertEquals(
                ContainerProperties.AckMode.MANUAL,
                factory.getContainerProperties().getAckMode(),
                "expected.ackMode=MANUAL actual.ackMode=%s".formatted(factory.getContainerProperties().getAckMode())
        );
        assertEquals(
                priorityExecutor,
                factory.getContainerProperties().getListenerTaskExecutor(),
                "expected.listenerExecutor=priorityExecutor actual.listenerExecutor=%s"
                        .formatted(factory.getContainerProperties().getListenerTaskExecutor())
        );
    }

    /**
     * Проверяет настройки protobuf listener container factory.
     */
    @Test
    void protoKafkaListenerContainerFactoryAppliesAckModeConcurrencyAndExecutor() {
        ConcurrentKafkaListenerContainerFactory<String, EmailPayload2> factory = config.protoKafkaListenerContainerFactory();

        // Как и в JSON-ветке, сверяем concurrency, ack mode и выделенный executor.
        Integer concurrency = (Integer) ReflectionTestUtils.getField(factory, "concurrency");

        assertEquals(2, concurrency, "expected.concurrency=2 actual.concurrency=%s".formatted(concurrency));
        assertEquals(
                ContainerProperties.AckMode.MANUAL,
                factory.getContainerProperties().getAckMode(),
                "expected.ackMode=MANUAL actual.ackMode=%s".formatted(factory.getContainerProperties().getAckMode())
        );
        assertEquals(
                protoExecutor,
                factory.getContainerProperties().getListenerTaskExecutor(),
                "expected.listenerExecutor=protoExecutor actual.listenerExecutor=%s"
                        .formatted(factory.getContainerProperties().getListenerTaskExecutor())
        );
    }
}
