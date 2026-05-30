package com.flexikanban.userservice.config;

import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.ByteArrayDeserializer;
import org.apache.kafka.common.serialization.ByteArraySerializer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.kafka.KafkaProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.core.ProducerFactory;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.ContainerProperties;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.util.backoff.FixedBackOff;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.Executor;

/**
 * Конфигурация Kafka producer/consumer/listener factory для user-service.
 *
 * <p>Задача этой конфигурации:
 * сделать поведение Kafka неявных дефолтов как можно более предсказуемым,
 * особенно в частях, где важны idempotence, транзакции и ручной ack.</p>
 */
@Configuration
public class KafkaConfig {

    /**
     * Единое имя listener factory.
     *
     * <p>Вынесено в константу,
     * чтобы строка не дублировалась отдельно в конфиге и в `@KafkaListener`.</p>
     */
    public static final String DEFAULT_KAFKA_LISTENER_CONTAINER_FACTORY_BEAN_NAME = "kafkaListenerContainerFactory";
    public static final String KAFKA_PUBLISHER_EXECUTOR_BEAN_NAME = "kafkaPublisherExecutor";

    /**
     * Явные значения producer-настроек по умолчанию.
     */
    private static final String DEFAULT_ACKS = "all";
    private static final int DEFAULT_PRODUCER_RETRIES = 100;
    private static final int DEFAULT_MAX_IN_FLIGHT_REQUESTS = 5;

    /**
     * Явные значения listener retry policy по умолчанию.
     */
    private static final long DEFAULT_LISTENER_RETRY_INTERVAL_MS = 1_000L;
    private static final long DEFAULT_LISTENER_RETRY_ATTEMPTS = 3L;
    private static final int DEFAULT_PUBLISHER_ASYNC_THREADS = 4;
    private static final int DEFAULT_PUBLISHER_ASYNC_QUEUE_CAPACITY = 100;

    /**
     * Явное значение isolation level для consumer-а.
     */
    private static final String READ_COMMITTED = "read_committed";

    /**
     * Префикс transaction id для Kafka producer-а.
     */
    @Value("${spring.kafka.producer.transaction-id-prefix:user-sync-tx-}")
    private String transactionIdPrefix;

    @Value("${app.kafka.publisher.async-threads:4}")
    private int kafkaPublisherAsyncThreads;

    @Value("${app.kafka.publisher.async-queue-capacity:100}")
    private int kafkaPublisherAsyncQueueCapacity;

    /**
     * Создаёт фабрику producer-ов Kafka.
     *
     * <p>Даже если часть значений уже пришла из `application.yml`,
     * здесь дополнительно фиксируются важные параметры через `putIfAbsent`,
     * чтобы поведение не зависело от внешней конфигурации случайным образом.</p>
     */
    @Bean
    public ProducerFactory<String, byte[]> producerFactory(KafkaProperties kafkaProperties) {
        Map<String, Object> configProps = new HashMap<>(kafkaProperties.buildProducerProperties());

        // Явно фиксируем адреса Kafka broker-ов.
        configProps.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, kafkaProperties.getBootstrapServers());

        // Явно фиксируем формат ключа и payload.
        configProps.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        configProps.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, ByteArraySerializer.class);

        // Явно задаём базовые надёжностные настройки,
        // если внешняя конфигурация их не передала.
        configProps.putIfAbsent(ProducerConfig.ACKS_CONFIG, DEFAULT_ACKS);
        configProps.putIfAbsent(ProducerConfig.RETRIES_CONFIG, DEFAULT_PRODUCER_RETRIES);
        configProps.putIfAbsent(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, true);
        configProps.putIfAbsent(ProducerConfig.MAX_IN_FLIGHT_REQUESTS_PER_CONNECTION, DEFAULT_MAX_IN_FLIGHT_REQUESTS);

        // Нормализуем transaction id prefix, потому что пустое значение для транзакционного producer-а недопустимо.
        String normalizedTransactionIdPrefix = transactionIdPrefix == null ? "" : transactionIdPrefix.trim();
        if (normalizedTransactionIdPrefix.isBlank()) {
            throw new IllegalStateException("spring.kafka.producer.transaction-id-prefix не должен быть пустым");
        }

        DefaultKafkaProducerFactory<String, byte[]> factory = new DefaultKafkaProducerFactory<>(configProps);

        // Включаем транзакционность producer-а.
        factory.setTransactionIdPrefix(normalizedTransactionIdPrefix);
        return factory;
    }

    /**
     * Создаёт KafkaTemplate для отправки сообщений.
     */
    @Bean
    public KafkaTemplate<String, byte[]> kafkaTemplate(ProducerFactory<String, byte[]> producerFactory) {
        return new KafkaTemplate<>(producerFactory);
    }

    /**
     * Выделенный executor для async publish задач KafkaPublisher.
     *
     * <p>Сетевой publish по-прежнему ждёт broker ack внутри worker thread,
     * но больше не блокирует поток OutboxProcessor.</p>
     */
    @Bean(name = KAFKA_PUBLISHER_EXECUTOR_BEAN_NAME)
    public Executor kafkaPublisherExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setThreadNamePrefix("kafka-publish-");
        executor.setCorePoolSize(normalizePositive("app.kafka.publisher.async-threads", kafkaPublisherAsyncThreads, DEFAULT_PUBLISHER_ASYNC_THREADS));
        executor.setMaxPoolSize(normalizePositive("app.kafka.publisher.async-threads", kafkaPublisherAsyncThreads, DEFAULT_PUBLISHER_ASYNC_THREADS));
        executor.setQueueCapacity(normalizeNonNegative(
                "app.kafka.publisher.async-queue-capacity",
                kafkaPublisherAsyncQueueCapacity,
                DEFAULT_PUBLISHER_ASYNC_QUEUE_CAPACITY
        ));
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(30);
        executor.initialize();
        return executor;
    }

    /**
     * Создаёт фабрику consumer-ов Kafka.
     */
    @Bean
    public ConsumerFactory<String, byte[]> consumerFactory(KafkaProperties kafkaProperties) {
        Map<String, Object> configProps = new HashMap<>(kafkaProperties.buildConsumerProperties());

        // Явно фиксируем адреса broker-ов и форматы сериализации.
        configProps.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, kafkaProperties.getBootstrapServers());
        configProps.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        configProps.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, ByteArrayDeserializer.class);

        // Явно отключаем auto-commit и читаем только завершённые транзакции.
        configProps.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false);
        configProps.put(ConsumerConfig.ISOLATION_LEVEL_CONFIG, READ_COMMITTED);

        return new DefaultKafkaConsumerFactory<>(configProps);
    }

    /**
     * Создаёт общий error handler для Kafka listener-ов.
     *
     * <p>Это даёт контролируемое поведение на случай неожиданной ошибки,
     * которую listener сам не перехватил и не обработал локально.</p>
     */
    @Bean
    public CommonErrorHandler kafkaCommonErrorHandler() {
        DefaultErrorHandler errorHandler = new DefaultErrorHandler(
                new FixedBackOff(DEFAULT_LISTENER_RETRY_INTERVAL_MS, DEFAULT_LISTENER_RETRY_ATTEMPTS)
        );

        // Не просим контейнер автоматически подтверждать offset после обработки ошибки.
        // В user-service listener-ы работают в ручном ack-режиме.
        errorHandler.setAckAfterHandle(false);
        return errorHandler;
    }

    /**
     * Создаёт listener factory для `@KafkaListener`.
     *
     * <p>Factory использует ручной ack и общий error handler,
     * чтобы поведение потребителя было управляемым и воспроизводимым.</p>
     */
    @Bean(name = DEFAULT_KAFKA_LISTENER_CONTAINER_FACTORY_BEAN_NAME)
    public ConcurrentKafkaListenerContainerFactory<String, byte[]> kafkaListenerContainerFactory(
            ConsumerFactory<String, byte[]> consumerFactory,
            CommonErrorHandler kafkaCommonErrorHandler
    ) {
        ConcurrentKafkaListenerContainerFactory<String, byte[]> factory =
                new ConcurrentKafkaListenerContainerFactory<>();

        // Подключаем ранее созданную фабрику consumer-ов.
        factory.setConsumerFactory(consumerFactory);

        // Подтверждение offset-а выполняется вручную из listener-а.
        factory.getContainerProperties().setAckMode(ContainerProperties.AckMode.MANUAL_IMMEDIATE);

        // Общий обработчик ошибок пригодится для нештатных исключений,
        // которые не были поглощены конкретным listener-ом.
        factory.setCommonErrorHandler(kafkaCommonErrorHandler);

        return factory;
    }

    private int normalizePositive(String propertyName, int configuredValue, int fallback) {
        if (configuredValue > 0) {
            return configuredValue;
        }
        if (fallback > 0) {
            return fallback;
        }
        throw new IllegalStateException(propertyName + " должен быть больше 0");
    }

    private int normalizeNonNegative(String propertyName, int configuredValue, int fallback) {
        if (configuredValue >= 0) {
            return configuredValue;
        }
        if (fallback >= 0) {
            return fallback;
        }
        throw new IllegalStateException(propertyName + " не должен быть отрицательным");
    }
}
