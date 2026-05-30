package com.flexikanban.userservice.config;

import com.flexikanban.userservice.repository.AppUserRepository;
import com.flexikanban.userservice.repository.ConfirmationTokenRepository;
import com.flexikanban.userservice.repository.RefreshTokenRepository;
import com.flexikanban.userservice.repository.TrustedClientRepository;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.binder.MeterBinder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

/**
 * Конфигурация пользовательских бизнес-метрик для Prometheus/Micrometer.
 *
 * <p>Здесь регистрируются не системные, а предметные показатели сервиса:
 * число пользователей, токенов и доверенных клиентов.</p>
 */
@Configuration
public class CustomPrometheusConfig {

    /**
     * Имена метрик вынесены в константы,
     * чтобы не размазывать строковые литералы по коду.
     */
    private static final String USERS_TOTAL_METRIC = "flexikanban_user_service_users";
    private static final String USERS_ENABLED_TOTAL_METRIC = "flexikanban_user_service_users_enabled";
    private static final String USERS_LOCKED_TOTAL_METRIC = "flexikanban_user_service_users_locked";
    private static final String USERS_SAFE_MODE_TOTAL_METRIC = "flexikanban_user_service_users_safe_mode";
    private static final String USERS_MARKETING_OPT_IN_TOTAL_METRIC = "flexikanban_user_service_users_marketing_opt_in";
    private static final String REFRESH_TOKENS_ACTIVE_TOTAL_METRIC = "flexikanban_user_service_refresh_tokens_active";
    private static final String CONFIRMATION_TOKENS_PENDING_TOTAL_METRIC = "flexikanban_user_service_confirmation_tokens_pending";
    private static final String TRUSTED_CLIENTS_TOTAL_METRIC = "flexikanban_user_service_trusted_clients";
    private static final String TRUSTED_CLIENTS_ACTIVE_TOTAL_METRIC = "flexikanban_user_service_trusted_clients_active";
    private static final String TRUSTED_CLIENTS_INTROSPECTION_TOTAL_METRIC = "flexikanban_user_service_trusted_clients_introspection";

    /**
     * Регистрирует все бизнес-метрики сервиса.
     *
     * <p>Возвращаем тип {@link MeterBinder}, а не технический {@code Object},
     * потому что так код прямо выражает своё назначение: привязать метрики к реестру.</p>
     */
    @Bean
    public MeterBinder userServiceBusinessMetrics(
            AppUserRepository appUserRepository,
            RefreshTokenRepository refreshTokenRepository,
            ConfirmationTokenRepository confirmationTokenRepository,
            TrustedClientRepository trustedClientRepository,
            Clock clock
    ) {
        return registry -> {

            // Метрики по пользователям.
            Gauge.builder(USERS_TOTAL_METRIC, appUserRepository, repo -> (double) repo.count())
                    .description("Total users in user-service")
                    .register(registry);
            Gauge.builder(USERS_ENABLED_TOTAL_METRIC, appUserRepository, repo -> (double) repo.countByEnableTrue())
                    .description("Enabled users")
                    .register(registry);
            Gauge.builder(USERS_LOCKED_TOTAL_METRIC, appUserRepository, repo -> (double) repo.countByLockedTrue())
                    .description("Locked users")
                    .register(registry);
            Gauge.builder(USERS_SAFE_MODE_TOTAL_METRIC, appUserRepository, repo -> (double) repo.countBySafeModeTrue())
                    .description("Users with safe mode enabled")
                    .register(registry);
            Gauge.builder(USERS_MARKETING_OPT_IN_TOTAL_METRIC, appUserRepository,
                            repo -> (double) repo.countByMarketingNewsletterSubscribedTrueAndMarketingConsentGivenAtIsNotNull())
                    .description("Users with active marketing newsletter consent")
                    .register(registry);

            // Метрики по токенам.
            Gauge.builder(REFRESH_TOKENS_ACTIVE_TOTAL_METRIC, refreshTokenRepository,
                            repo -> (double) repo.countByExpiryDateAfter(clock.instant()))
                    .description("Active refresh tokens")
                    .register(registry);
            Gauge.builder(CONFIRMATION_TOKENS_PENDING_TOTAL_METRIC, confirmationTokenRepository,
                            repo -> (double) repo.countByConfirmedAtIsNullAndExpiresAtAfter(
                                    LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC)
                            ))
                    .description("Pending confirmation tokens")
                    .register(registry);

            // Метрики по доверенным сервисным клиентам.
            Gauge.builder(TRUSTED_CLIENTS_TOTAL_METRIC, trustedClientRepository, repo -> (double) repo.count())
                    .description("Trusted SSO clients")
                    .register(registry);
            Gauge.builder(TRUSTED_CLIENTS_ACTIVE_TOTAL_METRIC, trustedClientRepository,
                            repo -> (double) repo.countByActiveTrue())
                    .description("Active trusted clients")
                    .register(registry);
            Gauge.builder(TRUSTED_CLIENTS_INTROSPECTION_TOTAL_METRIC, trustedClientRepository,
                            repo -> (double) repo.countByAllowIntrospectionTrue())
                    .description("Trusted clients with introspection enabled")
                    .register(registry);
        };
    }
}
