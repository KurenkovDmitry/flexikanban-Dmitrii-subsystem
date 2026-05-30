package com.flexikanban.emailsender.configs;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Конфигурация HTTP-безопасности для email-sender.
 *
 * <p>Сервис не предоставляет широкий пользовательский REST API,
 * но всё же защищает любые непредусмотренные endpoint'ы JWT-аутентификацией.
 * Исключение сделано только для actuator-маршрутов, которые нужны мониторингу.</p>
 */
@Configuration
public class SecurityConfig {

    /**
     * Ожидаемый issuer входящих JWT.
     */
    @Value("${auth.jwt.issuer:http://user-service:8080}")
    private String issuer;

    /**
     * Требуемый audience входящих JWT.
     */
    @Value("${auth.jwt.audience:flexikanban-services}")
    private String audience;

    /**
     * Явный URL JWKS, если он задан отдельной конфигурацией.
     */
    @Value("${auth.jwt.jwks-url:}")
    private String jwksUrl;

    /**
     * Собирает stateless security chain для сервиса.
     *
     * @param http конструктор Spring Security
     * @return готовая цепочка безопасности
     * @throws Exception ошибка конфигурации Spring Security
     */
    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                // У сервиса нет cookie-session логики, поэтому CSRF здесь не нужен.
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        // Мониторинг и health checks должны быть доступны без JWT.
                        .requestMatchers("/actuator/**").permitAll()
                        .anyRequest().authenticated()
                )
                // Для остальных endpoint'ов сервис работает как OAuth2 resource server.
                .oauth2ResourceServer(oauth2 -> oauth2.jwt(Customizer.withDefaults()));
        return http.build();
    }

    /**
     * Создаёт JWT decoder с проверкой issuer и audience.
     *
     * @return {@link JwtDecoder}, валидирующий входящие access token
     */
    @Bean
    public JwtDecoder jwtDecoder() {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSetUri(resolveJwksUrl()).build();
        OAuth2TokenValidator<Jwt> validator = new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer(normalizeIssuer(issuer)),
                audienceValidator()
        );
        decoder.setJwtValidator(validator);
        return decoder;
    }

    /**
     * Валидирует, что access token содержит нужный audience.
     *
     * @return validator audience claim
     */
    private OAuth2TokenValidator<Jwt> audienceValidator() {
        return jwt -> {
            if (jwt.getAudience().contains(audience)) {
                return OAuth2TokenValidatorResult.success();
            }
            return OAuth2TokenValidatorResult.failure(new OAuth2Error(
                    "invalid_token",
                    "The required audience is missing",
                    null
            ));
        };
    }

    /**
     * Возвращает конечный JWKS URL.
     *
     * <p>Если явный URL не передан, он собирается из issuer
     * по стандартному пути {@code /.well-known/jwks.json}.</p>
     *
     * @return URL JWKS endpoint'а
     */
    private String resolveJwksUrl() {
        String candidate = jwksUrl == null ? "" : jwksUrl.trim();
        if (!candidate.isEmpty()) {
            return candidate;
        }
        return normalizeIssuer(issuer) + "/.well-known/jwks.json";
    }

    /**
     * Нормализует issuer/JWKS base URL, убирая хвостовые слэши.
     *
     * @param value сырое строковое значение из конфигурации
     * @return нормализованное значение без хвостового `/`
     */
    private String normalizeIssuer(String value) {
        String candidate = value == null ? "" : value.trim();
        while (candidate.endsWith("/")) {
            candidate = candidate.substring(0, candidate.length() - 1);
        }
        return candidate;
    }
}
