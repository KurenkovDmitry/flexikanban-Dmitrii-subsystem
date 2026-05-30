package com.flexikanban.emailsender;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * Unit-тесты конфигурации Micrometer-метрик email-sender.
 *
 * <p>Проверяем, что регистрируются нужные имена, описания и service-tag'и,
 * потому что именно они потом используются в мониторинге и dashboard'ах.</p>
 */
class MetricsConfigTest {

    /**
     * Проверяет регистрацию счётчика отправленных писем.
     */
    @Test
    void emailCounterRegistersExpectedMetric() {
        MetricsConfig config = new MetricsConfig();
        SimpleMeterRegistry registry = new SimpleMeterRegistry();

        // Регистрируем counter в простом in-memory registry.
        Counter counter = config.emailCounter(registry);

        assertNotNull(counter, "expected.counter!=null actual.counter=null");
        assertEquals(
                "email.sent.count",
                counter.getId().getName(),
                "expected.counter.name='email.sent.count' actual.counter.name='%s'".formatted(counter.getId().getName())
        );
        assertEquals(
                "Number of emails sent",
                counter.getId().getDescription(),
                "expected.counter.description='Number of emails sent' actual.counter.description='%s'".formatted(counter.getId().getDescription())
        );
        assertEquals(
                "email-sender",
                counter.getId().getTag("service"),
                "expected.counter.tag.service='email-sender' actual.counter.tag.service='%s'".formatted(counter.getId().getTag("service"))
        );
    }

    /**
     * Проверяет регистрацию timer'а длительности отправки.
     */
    @Test
    void emailTimerRegistersExpectedMetric() {
        MetricsConfig config = new MetricsConfig();
        SimpleMeterRegistry registry = new SimpleMeterRegistry();

        // Регистрируем timer и проверяем, что он совпадает с ожиданиями мониторинга.
        Timer timer = config.emailTimer(registry);

        assertNotNull(timer, "expected.timer!=null actual.timer=null");
        assertEquals(
                "email.sent.duration",
                timer.getId().getName(),
                "expected.timer.name='email.sent.duration' actual.timer.name='%s'".formatted(timer.getId().getName())
        );
        assertEquals(
                "Time taken to send emails",
                timer.getId().getDescription(),
                "expected.timer.description='Time taken to send emails' actual.timer.description='%s'".formatted(timer.getId().getDescription())
        );
        assertEquals(
                "email-sender",
                timer.getId().getTag("service"),
                "expected.timer.tag.service='email-sender' actual.timer.tag.service='%s'".formatted(timer.getId().getTag("service"))
        );
    }
}
