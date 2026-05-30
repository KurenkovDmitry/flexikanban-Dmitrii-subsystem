package com.flexikanban.userservice.config;

import com.flexikanban.userservice.model.DataSecret;
import com.flexikanban.userservice.model.Who;
import com.flexikanban.userservice.security.UserSecurityPrincipal;
import com.flexikanban.userservice.security.jwt.AccessTokenClaimsFactory;
import com.flexikanban.userservice.security.jwt.JwtAuthenticationFilterRS;
import com.flexikanban.userservice.security.jwt.JwtTokenProviderRS;
import com.flexikanban.userservice.service.RefreshTokenService;
import com.flexikanban.userservice.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.authentication.builders.AuthenticationManagerBuilder;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;

/**
 * Основная конфигурация HTTP-безопасности user-service.
 *
 * <p>Архитектурная идея здесь простая:
 * вместо одной большой и слишком общей security-конфигурации
 * сервис использует несколько узких цепочек безопасности,
 * каждая из которых отвечает только за свой тип endpoint-ов.</p>
 *
 * <p>Это даёт три практических преимущества:
 * <ul>
 *   <li>правила легче читать и сопровождать;</li>
 *   <li>сложнее случайно открыть чувствительный endpoint;</li>
 *   <li>новые HTTP-пути по умолчанию не становятся публичными.</li>
 * </ul>
 * </p>
 */
@Configuration
@RequiredArgsConstructor
public class SecurityConfig {

    /**
     * Путь к публичной отдаче аватаров.
     */
    private static final String AVATARS_PATH_PATTERN = "/avatars/**";

    /**
     * Общий шаблон для REST API user-service.
     */
    private static final String API_PATH_PATTERN = "/api/**";

    /**
     * Общий шаблон для internal API, используемого только доверенными сервисами.
     */
    private static final String INTERNAL_API_PATH_PATTERN = "/api/users/internal/**";

    /**
     * Стандартный путь Spring Boot error-controller.
     *
     * <p>Его нужно оставить доступным, иначе deny-by-default цепочка
     * начнёт превращать обычные 404/500 в неожиданные 403.</p>
     */
    private static final String ERROR_PATH = "/error";

    /**
     * Публичные endpoint-ы пользовательской регистрации и восстановления.
     */
    private static final String REGISTER_PATH = "/api/users/register";
    private static final String CONFIRM_PATH = "/api/users/confirm";
    private static final String FORGOT_PASSWORD_PATH = "/api/users/forgot-password";

    /**
     * Три публичных auth endpoint-а.
     *
     * <p>Мы перечисляем их явно, а не открываем весь `/api/users/auth/**`,
     * чтобы новые auth-пути не становились публичными автоматически.</p>
     */
    private static final String AUTH_LOGIN_PATH = "/api/users/auth/login";
    private static final String AUTH_REFRESH_PATH = "/api/users/auth/refresh";
    private static final String AUTH_LOGOUT_PATH = "/api/users/auth/logout";

    /**
     * Значения CORS по умолчанию.
     *
     * <p>Они нужны на случай, если внешняя конфигурация не передана,
     * чтобы сервис продолжал корректно работать в локальной разработке.</p>
     */
    private static final List<String> DEFAULT_ALLOWED_ORIGIN_PATTERNS = List.of("http://localhost:5173");
    private static final List<String> DEFAULT_ALLOWED_METHODS = List.of("GET", "POST", "PUT", "DELETE", "OPTIONS");
    private static final List<String> DEFAULT_ALLOWED_HEADERS = List.of("Content-Type", "Authorization");

    /**
     * Сервис пользователей.
     *
     * <p>Он используется и как UserDetailsService,
     * и как источник доменных данных пользователя.</p>
     */
    private final UserService userService;

    /**
     * Компонент для проверки и разбора входящих JWT.
     */
    private final JwtTokenProviderRS jwtTokenProviderRS;

    /**
     * Общий helper access token claims для выпуска и чтения ролей из JWT.
     */
    private final AccessTokenClaimsFactory accessTokenClaimsFactory;

    /**
     * Сервис refresh-сессий нужен и security-фильтру,
     * чтобы отозванный device-access переставал работать сразу, а не только после TTL access JWT.
     */
    private final RefreshTokenService refreshTokenService;

    /**
     * Компонент хеширования и проверки паролей.
     */
    private final PasswordEncoder passwordEncoder;

    /**
     * Секрет для internal API.
     *
     * <p>Если он пустой, internal API должен считаться неготовым к работе.</p>
     */
    @Value("${user.internal.api.token:}")
    private String internalApiToken;

    /**
     * Список разрешённых origin pattern-ов для браузерного клиента.
     */
    @Value("${app.security.cors.allowed-origin-patterns:http://localhost:5173}")
    private List<String> allowedOriginPatterns;

    /**
     * Список разрешённых HTTP-методов для CORS.
     */
    @Value("${app.security.cors.allowed-methods:GET,POST,PUT,DELETE,OPTIONS}")
    private List<String> allowedMethods;

    /**
     * Список разрешённых HTTP-заголовков для CORS.
     */
    @Value("${app.security.cors.allowed-headers:Content-Type,Authorization}")
    private List<String> allowedHeaders;

    /**
     * Время, на которое браузер может кэшировать результат preflight-запроса.
     */
    @Value("${app.security.cors.max-age-seconds:3600}")
    private long corsMaxAgeSeconds;

    /**
     * Создаёт кастомный AuthenticationProvider для проверки логина и пароля.
     *
     * <p>Внутри используется стандартный DaoAuthenticationProvider,
     * но проверка пароля переопределена,
     * потому что текущая схема сервиса сравнивает не просто пароль,
     * а строку вида `salt + password`.</p>
     */
    @Bean
    public AuthenticationProvider authenticationProvider() {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider() {
            @Override
            protected void additionalAuthenticationChecks(UserDetails userDetails,
                                                          UsernamePasswordAuthenticationToken authentication)
                    throws AuthenticationException {

                // Получаем пароль, который прислал пользователь в login-запросе.
                Object credentials = authentication.getCredentials();
                String presentedPassword = credentials == null ? "" : credentials.toString();

                // Достаём соль пользователя.
                // В штатном сценарии она уже лежит в custom principal,
                // поэтому второй запрос в БД не нужен.
                String saltedPassword = resolveSalt(userDetails) + presentedPassword;

                // Сравниваем получившуюся строку с хэшем, который хранится в системе.
                if (!passwordEncoder.matches(saltedPassword, userDetails.getPassword())) {
                    throw new BadCredentialsException("Неверный пароль");
                }
            }

            /**
             * Возвращает соль пользователя для проверки пароля.
             *
             * <p>Если principal уже расширенный — берём соль прямо из него.
             * Иначе остаётся fallback-путь через БД как защитный вариант,
             * чтобы провайдер не ломался при нестандартном UserDetails.</p>
             */
            private String resolveSalt(UserDetails userDetails) {
                if (userDetails instanceof UserSecurityPrincipal principal) {
                    return principal.getSalt();
                }

                // Это fallback-ветка на случай нештатного principal.
                // В обычной работе сервиса она не должна использоваться.
                Who who = userService.getWhoRepository().findByEmail(userDetails.getUsername())
                        .orElseThrow(() -> new UsernameNotFoundException("Пользователь не найден"));
                DataSecret dataSecret = who.getAppUser().getDataSecret();
                return dataSecret.getSalt();
            }
        };

        // Сообщаем Spring Security, откуда загружать пользователя.
        provider.setUserDetailsService(userService);

        // Сообщаем Spring Security, какой encoder использовать при сравнении пароля.
        provider.setPasswordEncoder(passwordEncoder);
        return provider;
    }

    /**
     * Публичная цепочка безопасности для аватаров.
     *
     * <p>Аватары отдаются без авторизации,
     * но при этом цепочка остаётся stateless и без стандартных form/http-basic механизмов.</p>
     */
    @Bean
    @Order(0)
    public SecurityFilterChain avatarsFilterChain(HttpSecurity http) throws Exception {
        applyStatelessDefaults(http);
        http
                .securityMatcher(AVATARS_PATH_PATTERN)
                .cors(AbstractHttpConfigurer::disable)
                .authorizeHttpRequests(auth -> auth.anyRequest().permitAll());
        return http.build();
    }

    /**
     * Создаёт AuthenticationManager приложения.
     *
     * <p>Он нужен там, где сервис сам инициирует процесс аутентификации,
     * например в auth-контроллере.</p>
     */
    @Bean
    public AuthenticationManager authManager(HttpSecurity http) throws Exception {
        return http.getSharedObject(AuthenticationManagerBuilder.class)
                .authenticationProvider(authenticationProvider())
                .build();
    }

    /**
     * Публичная цепочка для discovery, swagger и ограниченного набора actuator endpoint-ов.
     *
     * <p>Здесь принцип такой:
     * открываем только то, что действительно нужно снаружи,
     * а не весь `/actuator/**` целиком.</p>
     */
    @Bean
    @Order(1)
    public SecurityFilterChain docsFilterChain(HttpSecurity http) throws Exception {
        applyStatelessDefaults(http);
        http
                .securityMatcher(
                        "/.well-known/**",
                        "/oauth2/introspect",
                        "/v3/api-docs/**",
                        "/swagger-ui.html",
                        "/swagger-ui/**",
                        "/actuator/health",
                        "/actuator/health/**",
                        "/actuator/info",
                        "/actuator/prometheus"
                )
                .cors(AbstractHttpConfigurer::disable)
                .authorizeHttpRequests(auth -> auth.anyRequest().permitAll());
        return http.build();
    }

    /**
     * Цепочка безопасности для internal API.
     *
     * <p>Здесь запрос сначала проходит через фильтр internal токена,
     * и только после этого считается аутентифицированным.</p>
     */
    @Bean
    @Order(2)
    public SecurityFilterChain internalApiFilterChain(HttpSecurity http) throws Exception {
        applyStatelessDefaults(http);
        http
                .securityMatcher(INTERNAL_API_PATH_PATTERN)
                .cors(AbstractHttpConfigurer::disable)
                .authorizeHttpRequests(auth -> auth.anyRequest().authenticated())
                .addFilterBefore(
                        new InternalApiTokenAuthenticationFilter(internalApiToken),
                        UsernamePasswordAuthenticationFilter.class
                );
        return http.build();
    }

    /**
     * Отдельная цепочка только для публичных auth endpoint-ов.
     *
     * <p>Мы не открываем весь `/api/users/auth/**` шаблоном.
     * Вместо этого перечисляем ровно три разрешённых пути,
     * а всё новое и неописанное попадёт в deny-by-default fallback.</p>
     */
    @Bean
    @Order(3)
    public SecurityFilterChain authFilterChain(HttpSecurity http) throws Exception {
        applyStatelessDefaults(http);
        http
                .securityMatcher(
                        AUTH_LOGIN_PATH,
                        AUTH_REFRESH_PATH,
                        AUTH_LOGOUT_PATH
                )
                .authorizeHttpRequests(auth -> auth.anyRequest().permitAll())
                .cors(cors -> cors.configurationSource(corsConfigurationSource()));
        return http.build();
    }

    /**
     * Основная цепочка для REST API user-service.
     *
     * <p>Публичными остаются только регистрация, подтверждение email
     * и восстановление пароля.
     * Все остальные API endpoint-ы требуют Bearer JWT.</p>
     */
    @Bean
    @Order(4)
    public SecurityFilterChain apiFilterChain(HttpSecurity http) throws Exception {
        applyStatelessDefaults(http);
        http
                .securityMatcher(API_PATH_PATTERN)
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(
                                REGISTER_PATH,
                                CONFIRM_PATH,
                                FORGOT_PASSWORD_PATH
                        ).permitAll()
                        .anyRequest().authenticated()
                )
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .addFilterBefore(
                        new JwtAuthenticationFilterRS(jwtTokenProviderRS, accessTokenClaimsFactory, refreshTokenService),
                        UsernamePasswordAuthenticationFilter.class
                );
        return http.build();
    }

    /**
     * Fallback-цепочка для всего, что не попало в более ранние matcher-ы.
     *
     * <p>Это ключевой enterprise-защитный механизм:
     * неизвестные и случайно добавленные HTTP-пути не должны становиться публичными.
     * Поэтому поведение по умолчанию здесь — deny all.</p>
     */
    @Bean
    @Order(5)
    public SecurityFilterChain fallbackFilterChain(HttpSecurity http) throws Exception {
        applyStatelessDefaults(http);
        http
                .cors(AbstractHttpConfigurer::disable)
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(ERROR_PATH).permitAll()
                        .anyRequest().denyAll()
                );
        return http.build();
    }

    /**
     * Источник CORS-конфигурации для браузерных запросов.
     *
     * <p>Все значения берутся из внешней конфигурации,
     * чтобы origin-ы и методы не были зашиты в Java-коде.</p>
     */
    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();

        // Разрешённые origin pattern-ы.
        configuration.setAllowedOriginPatterns(normalizeCorsValues(allowedOriginPatterns, DEFAULT_ALLOWED_ORIGIN_PATTERNS));

        // Разрешённые HTTP-методы.
        configuration.setAllowedMethods(normalizeCorsValues(allowedMethods, DEFAULT_ALLOWED_METHODS));

        // Разрешённые HTTP-заголовки.
        configuration.setAllowedHeaders(normalizeCorsValues(allowedHeaders, DEFAULT_ALLOWED_HEADERS));

        // Разрешаем браузеру передавать credentials,
        // потому что refresh-flow использует cookie.
        configuration.setAllowCredentials(true);

        // Говорим браузеру, как долго можно кэшировать preflight-ответ.
        configuration.setMaxAge(corsMaxAgeSeconds);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }

    /**
     * Применяет общие stateless-настройки ко всем цепочкам безопасности.
     *
     * <p>Это нужно, чтобы сервис не включал лишние стандартные механизмы Spring Security,
     * вроде form login, logout endpoint-а или http basic по умолчанию.</p>
     */
    private void applyStatelessDefaults(HttpSecurity http) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS));
    }

    /**
     * Нормализует CORS-списки из внешней конфигурации.
     *
     * <p>Если список пустой или заполнен пробелами,
     * сервис автоматически откатывается к безопасным дефолтам для локальной разработки.</p>
     *
     * @param values список из конфигурации
     * @param defaults список по умолчанию
     * @return нормализованный итоговый список
     */
    private List<String> normalizeCorsValues(List<String> values, List<String> defaults) {
        List<String> normalized = values == null
                ? List.of()
                : values.stream()
                        .map(value -> value == null ? "" : value.trim())
                        .filter(value -> !value.isBlank())
                        .toList();
        return normalized.isEmpty() ? defaults : normalized;
    }
}
