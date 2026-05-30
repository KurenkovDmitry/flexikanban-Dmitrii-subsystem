package com.flexikanban.emailservice.config;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.context.annotation.*;

/**
 * Конфигурация метрик для Prometheus через Micrometer.
 * <p>
 * Регистрирует кастомные метрики для мониторинга количества отправленных писем
 * и времени, затраченного на их отправку.
 */
@Configuration
public class CustomPrometheusConfig {

    /**
     * Регистрирует счётчик (Counter), отслеживающий общее количество успешно отправленных писем.
     *
     * @param registry основной реестр метрик Micrometer, автоматически внедряемый Spring Boot
     * @return {@link Counter} с именем {@code email_service_sent_total}
     */
    @Bean
    public Counter emailCounter(MeterRegistry registry) {
        return Counter.builder("email_service_sent_total")
                .description("Total sent emails")
                .register(registry);
    }

    /**
     * Регистрирует таймер (Timer), измеряющий продолжительность операций отправки писем.
     *
     * @param registry основной реестр метрик Micrometer, автоматически внедряемый Spring Boot
     * @return {@link Timer} с именем {@code email_service_send_duration}
     */
    @Bean
    public Timer emailTimer(MeterRegistry registry) {
        return Timer.builder("email_service_send_duration")
                .description("Email sending duration")
                .register(registry);
    }
}
