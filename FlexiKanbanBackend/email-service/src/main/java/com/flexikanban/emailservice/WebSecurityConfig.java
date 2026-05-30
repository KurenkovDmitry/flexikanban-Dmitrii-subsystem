package com.flexikanban.emailservice;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.SecurityFilterChain;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;

/**
 * Конфигурация безопасности Spring Security для email-сервиса.
 */
@Configuration
public class WebSecurityConfig {
    /**
     * Название claim, из которого извлекаются прикладные роли пользователя.
     */
    private static final String ROLE_CLAIM = "roles";
    /**
     * Префикс, который требуется Spring Security для role-based authority.
     */
    private static final String ROLE_PREFIX = "ROLE_";
    /**
     * Поле legacy-формата, когда роль приходит в виде map-структуры.
     */
    private static final String LEGACY_AUTHORITY_FIELD = "authority";
    /**
     * Роль администратора, которой разрешён REST API email-сервиса.
     */
    private static final String ROLE_ADMIN = "ROLE_ADMIN";
    /**
     * Роль владельца системы, которой также разрешён REST API email-сервиса.
     */
    private static final String ROLE_OWNER = "ROLE_OWNER";

    /**
     * Базовый issuer access token, выпускаемого {@code user-service}.
     */
    @Value("${auth.jwt.issuer:http://user-service:8080}")
    private String issuer;

    /**
     * Обязательная audience, которой должен соответствовать сервисный JWT.
     */
    @Value("${auth.jwt.audience:flexikanban-services}")
    private String audience;

    /**
     * Явный URL JWKS, если он переопределён в окружении.
     */
    @Value("${auth.jwt.jwks-url:}")
    private String jwksUrl;

    /**
     * Собирает stateless security filter chain для REST API и служебных endpoint.
     *
     * @param http builder конфигурации Spring Security
     * @return настроенная цепочка фильтров
     * @throws Exception если Spring Security не смог собрать конфигурацию
     */
    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .cors(Customizer.withDefaults())
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        // Swagger и actuator остаются доступными без авторизации.
                        .requestMatchers(
                                "/swagger-ui.html",
                                "/swagger-ui/**",
                                "/v3/api-docs/**",
                                "/actuator/**"
                        ).permitAll()
                        // REST-ручки отправки писем оставляем только для admin/owner.
                        .requestMatchers("/api/email/**").hasAnyAuthority(ROLE_ADMIN, ROLE_OWNER)
                        .anyRequest().authenticated()
                )
                // Для bearer token используем resource-server режим с кастомным role converter.
                .oauth2ResourceServer(oauth2 -> oauth2.jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter())));
        return http.build();
    }

    /**
     * Создаёт JWT decoder с проверкой issuer и audience.
     *
     * @return decoder для access token от {@code user-service}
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
     * Создаёт converter, который дополняет стандартные authority ролями из custom claim.
     *
     * @return converter JWT -> Authentication
     */
    @Bean
    public Converter<Jwt, ? extends AbstractAuthenticationToken> jwtAuthenticationConverter() {
        JwtGrantedAuthoritiesConverter defaultAuthoritiesConverter = new JwtGrantedAuthoritiesConverter();
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(jwt -> {
            LinkedHashSet<GrantedAuthority> authorities = new LinkedHashSet<>();
            Collection<GrantedAuthority> defaultAuthorities = defaultAuthoritiesConverter.convert(jwt);
            if (defaultAuthorities != null) {
                authorities.addAll(defaultAuthorities);
            }
            // Дополняем стандартные scope-authority прикладными ролями из claim roles.
            authorities.addAll(extractRoleAuthorities(jwt.getClaim(ROLE_CLAIM)));
            return authorities;
        });
        return converter;
    }

    /**
     * Проверяет наличие требуемой audience в access token.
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
     * Вычисляет URL публикации JWKS.
     *
     * @return явно заданный JWKS URL либо стандартный endpoint issuer
     */
    private String resolveJwksUrl() {
        String candidate = jwksUrl == null ? "" : jwksUrl.trim();
        if (!candidate.isEmpty()) {
            return candidate;
        }
        return normalizeIssuer(issuer) + "/.well-known/jwks.json";
    }

    /**
     * Извлекает роли из claim произвольного формата и превращает их в {@link GrantedAuthority}.
     *
     * @param rawRoles claim roles как single value, iterable или legacy map
     * @return нормализованный набор authority
     */
    private Collection<GrantedAuthority> extractRoleAuthorities(Object rawRoles) {
        LinkedHashSet<GrantedAuthority> authorities = new LinkedHashSet<>();
        if (rawRoles instanceof Iterable<?> iterable) {
            for (Object item : iterable) {
                addRoleAuthority(authorities, item);
            }
            return authorities;
        }
        addRoleAuthority(authorities, rawRoles);
        return authorities;
    }

    /**
     * Добавляет одну роль в итоговый набор authority, если она корректна.
     *
     * @param authorities целевой набор authority
     * @param rawRole     исходное значение роли
     */
    private void addRoleAuthority(Collection<GrantedAuthority> authorities, Object rawRole) {
        Object candidate = rawRole;
        if (rawRole instanceof Map<?, ?> roleMap) {
            candidate = roleMap.get(LEGACY_AUTHORITY_FIELD);
        }
        if (!(candidate instanceof CharSequence authorityValue)) {
            return;
        }
        String normalizedRole = normalizeRoleName(authorityValue.toString());
        if (normalizedRole == null) {
            return;
        }
        authorities.add(new SimpleGrantedAuthority(normalizedRole));
    }

    /**
     * Нормализует имя роли к формату {@code ROLE_*}.
     *
     * @param rawRole исходное имя роли
     * @return нормализованное имя роли либо {@code null}, если вход пустой
     */
    private String normalizeRoleName(String rawRole) {
        if (rawRole == null) {
            return null;
        }
        String normalizedRole = rawRole.trim().toUpperCase(Locale.ROOT);
        if (normalizedRole.isBlank()) {
            return null;
        }
        if (!normalizedRole.startsWith(ROLE_PREFIX)) {
            normalizedRole = ROLE_PREFIX + normalizedRole;
        }
        return normalizedRole;
    }

    /**
     * Удаляет завершающие slash у issuer перед сравнением и сборкой URL.
     *
     * @param value исходное значение issuer
     * @return нормализованное значение issuer
     */
    private String normalizeIssuer(String value) {
        String candidate = value == null ? "" : value.trim();
        while (candidate.endsWith("/")) {
            candidate = candidate.substring(0, candidate.length() - 1);
        }
        return candidate;
    }
}
