package com.flexikanban.emailservice.config;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * Тесты конфигурации кастомных Prometheus-метрик email-сервиса.
 */
class CustomPrometheusConfigTest {

    /**
     * Проверяет регистрацию счётчика отправленных писем.
     */
    @Test
    void emailCounterRegistersExpectedMetric() {
        CustomPrometheusConfig config = new CustomPrometheusConfig();
        SimpleMeterRegistry registry = new SimpleMeterRegistry();

        Counter counter = config.emailCounter(registry);

        assertNotNull(counter, "expected.counter!=null actual.counter=null");
        assertEquals(
                "email_service_sent_total",
                counter.getId().getName(),
                "expected.counter.name='email_service_sent_total' actual.counter.name='%s'".formatted(counter.getId().getName())
        );
        assertEquals(
                "Total sent emails",
                counter.getId().getDescription(),
                "expected.counter.description='Total sent emails' actual.counter.description='%s'".formatted(counter.getId().getDescription())
        );
    }

    /**
     * Проверяет регистрацию таймера длительности отправки писем.
     */
    @Test
    void emailTimerRegistersExpectedMetric() {
        CustomPrometheusConfig config = new CustomPrometheusConfig();
        SimpleMeterRegistry registry = new SimpleMeterRegistry();

        Timer timer = config.emailTimer(registry);

        assertNotNull(timer, "expected.timer!=null actual.timer=null");
        assertEquals(
                "email_service_send_duration",
                timer.getId().getName(),
                "expected.timer.name='email_service_send_duration' actual.timer.name='%s'".formatted(timer.getId().getName())
        );
        assertEquals(
                "Email sending duration",
                timer.getId().getDescription(),
                "expected.timer.description='Email sending duration' actual.timer.description='%s'".formatted(timer.getId().getDescription())
        );
    }
}
