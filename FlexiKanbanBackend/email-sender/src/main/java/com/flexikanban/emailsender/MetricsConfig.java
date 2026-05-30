package com.flexikanban.emailsender;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;

/**
 * Конфигурация Micrometer-метрик для email-sender.
 *
 * <p>Сервис публикует небольшой набор бизнес-метрик:
 * количество успешно отправленных писем и длительность отправки.
 * Они нужны для Grafana/Prometheus и для быстрой диагностики деградации SMTP.</p>
 */
@Configuration
public class MetricsConfig {

    /**
     * Регистрирует счётчик успешно отправленных писем.
     *
     * <p>Бин создаётся только если в приложении уже поднят {@link MeterRegistry},
     * чтобы локальные или урезанные окружения без Micrometer не ломали старт сервиса.</p>
     *
     * @param meterRegistry реестр метрик Micrometer
     * @return {@link Counter} c метрикой количества отправленных писем
     */
    @Bean
    @ConditionalOnBean(MeterRegistry.class)
    public Counter emailCounter(MeterRegistry meterRegistry) {
        return Counter.builder("email.sent.count")
                .description("Number of emails sent")
                .tags("service", "email-sender")
                .register(meterRegistry);
    }

    /**
     * Регистрирует таймер длительности SMTP-отправки.
     *
     * <p>Эта метрика помогает отличать ситуацию "писем мало" от ситуации
     * "писем много, но SMTP начал отвечать медленно".</p>
     *
     * @param meterRegistry реестр метрик Micrometer
     * @return {@link Timer} c метрикой времени отправки письма
     */
    @Bean
    @ConditionalOnBean(MeterRegistry.class)
    public Timer emailTimer(MeterRegistry meterRegistry) {
        return Timer.builder("email.sent.duration")
                .description("Time taken to send emails")
                .tags("service", "email-sender")
                .register(meterRegistry);
    }
}
