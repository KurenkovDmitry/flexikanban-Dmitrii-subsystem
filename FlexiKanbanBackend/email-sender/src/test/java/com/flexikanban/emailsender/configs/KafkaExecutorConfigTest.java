package com.flexikanban.emailsender.configs;

import org.junit.jupiter.api.Test;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

/**
 * Unit-тесты конфигурации executor'ов Kafka listener'ов.
 *
 * <p>Проверяем, что thread pool действительно собирается
 * с нужными размерами, очередью и thread name prefix.</p>
 */
class KafkaExecutorConfigTest {

    /**
     * Проверяет настройки executor'а для priority listener'а.
     */
    @Test
    void priorityExecutorUsesConfiguredSettings() {
        KafkaExecutorConfig config = new KafkaExecutorConfig();

        // Подставляем настройки напрямую, чтобы тест не зависел от Spring Environment.
        ReflectionTestUtils.setField(config, "priorityCorePoolSize", 2);
        ReflectionTestUtils.setField(config, "priorityMaxPoolSize", 5);
        ReflectionTestUtils.setField(config, "priorityQueueCapacity", 33);

        ThreadPoolTaskExecutor executor = assertInstanceOf(ThreadPoolTaskExecutor.class, config.priorityExecutor());

        assertEquals(2, executor.getCorePoolSize(), "expected.corePoolSize=2 actual.corePoolSize=%d".formatted(executor.getCorePoolSize()));
        assertEquals(5, executor.getMaxPoolSize(), "expected.maxPoolSize=5 actual.maxPoolSize=%d".formatted(executor.getMaxPoolSize()));
        assertEquals(
                33,
                executor.getThreadPoolExecutor().getQueue().remainingCapacity(),
                "expected.queueCapacity=33 actual.queueRemainingCapacity=%d".formatted(executor.getThreadPoolExecutor().getQueue().remainingCapacity())
        );
        assertEquals(
                "priority-exec-",
                executor.getThreadNamePrefix(),
                "expected.threadPrefix='priority-exec-' actual.threadPrefix='%s'".formatted(executor.getThreadNamePrefix())
        );
    }

    /**
     * Проверяет настройки executor'а для protobuf listener'а.
     */
    @Test
    void protoExecutorUsesConfiguredSettings() {
        KafkaExecutorConfig config = new KafkaExecutorConfig();

        // Аналогично priority-ветке подставляем test-only значения через reflection.
        ReflectionTestUtils.setField(config, "protoCorePoolSize", 1);
        ReflectionTestUtils.setField(config, "protoMaxPoolSize", 3);
        ReflectionTestUtils.setField(config, "protoQueueCapacity", 21);

        ThreadPoolTaskExecutor executor = assertInstanceOf(ThreadPoolTaskExecutor.class, config.protoExecutor());

        assertEquals(1, executor.getCorePoolSize(), "expected.corePoolSize=1 actual.corePoolSize=%d".formatted(executor.getCorePoolSize()));
        assertEquals(3, executor.getMaxPoolSize(), "expected.maxPoolSize=3 actual.maxPoolSize=%d".formatted(executor.getMaxPoolSize()));
        assertEquals(
                21,
                executor.getThreadPoolExecutor().getQueue().remainingCapacity(),
                "expected.queueCapacity=21 actual.queueRemainingCapacity=%d".formatted(executor.getThreadPoolExecutor().getQueue().remainingCapacity())
        );
        assertEquals(
                "proto-exec-",
                executor.getThreadNamePrefix(),
                "expected.threadPrefix='proto-exec-' actual.threadPrefix='%s'".formatted(executor.getThreadNamePrefix())
        );
    }
}
