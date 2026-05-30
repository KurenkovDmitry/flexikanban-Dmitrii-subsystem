package com.flexikanban.emailsender.configs;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.AsyncTaskExecutor;

/**
 * Конфигурация отдельных executor'ов для Kafka-listener'ов email-sender.
 *
 * <p>Priority и protobuf-потоки обрабатываются раздельно,
 * чтобы всплеск одного типа сообщений не блокировал другой.
 * Для этого каждому listener'у выдаётся собственный {@link ThreadPoolTaskExecutor}.</p>
 */
@Configuration
public class KafkaExecutorConfig {

    /**
     * Базовое число потоков для priority listener'а.
     */
    @Value("${app.kafka.executors.priority.core-pool-size:1}")
    private int priorityCorePoolSize;

    /**
     * Верхняя граница числа потоков для priority listener'а.
     */
    @Value("${app.kafka.executors.priority.max-pool-size:1}")
    private int priorityMaxPoolSize;

    /**
     * Размер очереди задач priority listener'а.
     */
    @Value("${app.kafka.executors.priority.queue-capacity:20}")
    private int priorityQueueCapacity;

    /**
     * Базовое число потоков для protobuf listener'а.
     */
    @Value("${app.kafka.executors.proto.core-pool-size:1}")
    private int protoCorePoolSize;

    /**
     * Верхняя граница числа потоков для protobuf listener'а.
     */
    @Value("${app.kafka.executors.proto.max-pool-size:1}")
    private int protoMaxPoolSize;

    /**
     * Размер очереди задач protobuf listener'а.
     */
    @Value("${app.kafka.executors.proto.queue-capacity:20}")
    private int protoQueueCapacity;

    /**
     * Создаёт executor для priority JSON-listener'а.
     *
     * <p>Priority-поток обычно ожидает более быструю реакцию,
     * поэтому конфигурация выведена в отдельные настройки.</p>
     *
     * @return {@link AsyncTaskExecutor} для priority listener'а
     */
    @Bean("priorityExecutor")
    public AsyncTaskExecutor priorityExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(priorityCorePoolSize);
        executor.setMaxPoolSize(priorityMaxPoolSize);
        executor.setQueueCapacity(priorityQueueCapacity);
        executor.setThreadNamePrefix("priority-exec-");
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(10);

        // Инициализируем executor до возврата в Spring-контекст.
        executor.initialize();
        return executor;
    }

    /**
     * Создаёт executor для protobuf listener'а.
     *
     * <p>Этот поток обычно обслуживает системную доставку,
     * поэтому отделён от priority-контура и может настраиваться независимо.</p>
     *
     * @return {@link AsyncTaskExecutor} для protobuf listener'а
     */
    @Bean("protoExecutor")
    public AsyncTaskExecutor protoExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(protoCorePoolSize);
        executor.setMaxPoolSize(protoMaxPoolSize);
        executor.setQueueCapacity(protoQueueCapacity);
        executor.setThreadNamePrefix("proto-exec-");
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(10);

        // Инициализируем executor до возврата в Spring-контекст.
        executor.initialize();
        return executor;
    }
}
