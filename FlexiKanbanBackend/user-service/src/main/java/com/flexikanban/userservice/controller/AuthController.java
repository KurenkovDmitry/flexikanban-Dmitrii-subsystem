package com.flexikanban.userservice.controller;

import com.flexikanban.userservice.dto.LoginRequest;
import com.flexikanban.userservice.model.AppUser;
import com.flexikanban.userservice.model.RefreshToken;
import com.flexikanban.userservice.repository.WhoRepository;
import com.flexikanban.userservice.security.AuthThrottledException;
import com.flexikanban.userservice.security.EmailNotConfirmedException;
import com.flexikanban.userservice.security.RefreshTokenValidationException;
import com.flexikanban.userservice.security.UserSecurityPrincipal;
import com.flexikanban.userservice.security.jwt.AccessTokenClaimsFactory;
import com.flexikanban.userservice.security.jwt.JwtTokenProviderRS;
import com.flexikanban.userservice.service.AuthThrottleService;
import com.flexikanban.userservice.service.RefreshTokenService;
import com.flexikanban.userservice.service.TechnicalEmailNotificationService;
import com.flexikanban.userservice.web.CookieUtil;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * REST-контроллер, отвечающий за вход, refresh и logout.
 *
 * <p>Ключевая идея этой версии контроллера:
 * access token во всех основных auth-сценариях формируется
 * с одинаковой базовой структурой claims,
 * а refresh-ошибки больше не зависят от сырых RuntimeException.</p>
 */
@RestController
@RequestMapping("/api/users/auth")
@RequiredArgsConstructor
public class AuthController {

    /**
     * Ключ JSON-ответа, в котором возвращается access token.
     */
    private static final String ACCESS_TOKEN_RESPONSE_KEY = "accessToken";

    /**
     * Ключ JSON-ответа для текста ошибки.
     */
    private static final String ERROR_RESPONSE_KEY = "error";

    /**
     * Ключ JSON-ответа для машинно-читаемого кода ошибки.
     */
    private static final String CODE_RESPONSE_KEY = "code";

    /**
     * Ключ JSON-ответа для времени ожидания при throttle.
     */
    private static final String RETRY_AFTER_SECONDS_RESPONSE_KEY = "retry_after_seconds";

    /**
     * Машинно-читаемый код ошибки refresh endpoint-а.
     */
    private static final String INVALID_REFRESH_TOKEN_CODE = "INVALID_REFRESH_TOKEN";

    /**
     * Машинно-читаемый код ошибки для некорректного login request.
     */
    private static final String INVALID_AUTH_REQUEST_CODE = "INVALID_AUTH_REQUEST";

    private final AccessTokenClaimsFactory accessTokenClaimsFactory;
    private final JwtTokenProviderRS jwtTokenProviderRS;
    private final RefreshTokenService refreshTokenService;
    private final CookieUtil cookieUtil;
    private final AuthenticationManager authenticationManager;
    private final WhoRepository whoRepository;
    private final AuthThrottleService authThrottleService;
    private final TechnicalEmailNotificationService technicalEmailNotificationService;

    /**
     * Выполняет логин пользователя по email и паролю.
     */
    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody LoginRequest request,
                                   HttpServletRequest httpServletRequest,
                                   HttpServletResponse response) {

        // Подготавливаем безопасный DTO и выполняем раннюю проверку формы запроса,
        // чтобы не отправлять заведомо битые данные в auth manager.
        LoginRequest safeRequest = request != null ? request : new LoginRequest();
        safeRequest.validateForAuthentication();

        // Собираем контекст попытки входа.
        // Он нужен throttle-сервису, чтобы анализировать источник запроса и email.
        AuthThrottleService.LoginAttemptContext loginAttemptContext =
                authThrottleService.buildLoginAttempt(httpServletRequest, safeRequest);

        // До реальной аутентификации проверяем, разрешён ли сейчас логин.
        authThrottleService.assertLoginAllowed(loginAttemptContext);

        final Authentication authentication;
        try {
            // Передаём проверку логина и пароля в AuthenticationManager,
            // чтобы вся crypto/security-логика оставалась в настроенном provider-е.
            authentication = authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(safeRequest.getEmail(), safeRequest.getPassword())
            );
        } catch (AuthenticationException ex) {
            // Неудачный вход обязательно фиксируем,
            // иначе throttle не сможет накапливать защитные ограничения.
            authThrottleService.recordFailedLogin(loginAttemptContext);
            throw ex;
        }

        // Получаем email из уже подтверждённой аутентификации.
        String email = authentication.getName();

        // Сначала убеждаемся, что мы вообще умеем собрать claims пользователя.
        // Это лучше проверить до создания refresh-сессии, чтобы не плодить "пустые" записи при битом контексте.
        Map<String, Object> claims = resolveLoginClaims(authentication.getPrincipal(), email, null);
        if (claims == null) {
            return ResponseEntity.status(401).body(Map.of(ERROR_RESPONSE_KEY, "Пользователь не найден"));
        }

        AppUser authenticatedUser = findAuthenticatedUser(email).orElse(null);

        // Создаём refresh token и записываем его в cookie.
        RefreshToken refreshToken = refreshTokenService.createRefreshToken(
                email,
                httpServletRequest.getHeader(HttpHeaders.USER_AGENT)
        );

        // После создания серверной session-записи перевыпускаем claims уже с session_id,
        // чтобы access token можно было немедленно погасить при удалении этой сессии.
        claims = resolveLoginClaims(authentication.getPrincipal(), email, refreshToken.getId());
        String accessToken = jwtTokenProviderRS.createAccessToken(email, claims);

        authThrottleService.recordSuccessfulLogin(loginAttemptContext);
        cookieUtil.addRefreshTokenCookie(httpServletRequest, response, refreshToken.getToken());
        technicalEmailNotificationService.notifySuccessfulLoginIfEnabled(
                authenticatedUser,
                httpServletRequest.getHeader(HttpHeaders.USER_AGENT)
        );

        return ResponseEntity.ok(Map.of(ACCESS_TOKEN_RESPONSE_KEY, accessToken));
    }

    /**
     * Возвращает унифицированный ответ для неверных логина/пароля.
     */
    @ExceptionHandler(BadCredentialsException.class)
    public ResponseEntity<?> handleBadCredentials(BadCredentialsException ex) {
        return ResponseEntity.status(401).body(Map.of(ERROR_RESPONSE_KEY, "Неверный email или пароль"));
    }

    /**
     * Возвращает понятную 400-ошибку для битого login request.
     */
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<?> handleInvalidAuthRequest(IllegalArgumentException ex) {
        return ResponseEntity.badRequest().body(Map.of(
                ERROR_RESPONSE_KEY, ex.getMessage(),
                CODE_RESPONSE_KEY, INVALID_AUTH_REQUEST_CODE
        ));
    }

    /**
     * Возвращает понятную бизнес-ошибку для неподтверждённого email.
     */
    @ExceptionHandler(EmailNotConfirmedException.class)
    public ResponseEntity<?> handleEmailNotConfirmed(EmailNotConfirmedException ex) {
        return ResponseEntity.status(403).body(Map.of(
                ERROR_RESPONSE_KEY, "Email не подтверждён. Проверьте почту и завершите регистрацию",
                CODE_RESPONSE_KEY, ex.getReasonCode()
        ));
    }

    /**
     * Возвращает throttling-ответ с Retry-After.
     */
    @ExceptionHandler(AuthThrottledException.class)
    public ResponseEntity<?> handleAuthThrottled(AuthThrottledException ex) {
        return ResponseEntity.status(429)
                .header(HttpHeaders.RETRY_AFTER, Long.toString(ex.getRetryAfterSeconds()))
                .body(Map.of(
                        ERROR_RESPONSE_KEY, ex.getMessage(),
                        CODE_RESPONSE_KEY, ex.getCode(),
                        RETRY_AFTER_SECONDS_RESPONSE_KEY, ex.getRetryAfterSeconds()
                ));
    }

    /**
     * Нормализует ошибки refresh token и дополнительно очищает cookie.
     *
     * <p>Это важно, чтобы клиент не продолжал хранить заведомо битый или просроченный токен.</p>
     */
    @ExceptionHandler(RefreshTokenValidationException.class)
    public ResponseEntity<?> handleRefreshTokenValidation(
            RefreshTokenValidationException ex,
            HttpServletRequest request,
            HttpServletResponse response
    ) {
        cookieUtil.clearRefreshTokenCookie(request, response);
        return ResponseEntity.status(401).body(Map.of(
                ERROR_RESPONSE_KEY, "Refresh token недействителен или истёк",
                CODE_RESPONSE_KEY, INVALID_REFRESH_TOKEN_CODE
        ));
    }

    /**
     * Обновляет access token по refresh token из cookie.
     */
    @PostMapping("/refresh")
    public ResponseEntity<?> refresh(HttpServletRequest request, HttpServletResponse response) {

        // Достаём refresh token из cookie и валидируем его через сервис.
        String refreshTokenValue = cookieUtil.getRefreshTokenFromCookie(request);
        RefreshToken refreshToken = refreshTokenService.verifyRefreshToken(refreshTokenValue);

        // По refresh token восстанавливаем владельца токена.
        String email = normalizeLookupEmail(refreshToken.getEmail());
        if (email == null) {
            throw new RefreshTokenValidationException(
                    "REFRESH_TOKEN_OWNER_NOT_FOUND",
                    "Refresh token owner is not available"
            );
        }

        AuthContext authContext = findAuthContext(email)
                .orElseThrow(() -> new RefreshTokenValidationException(
                        "REFRESH_TOKEN_OWNER_NOT_FOUND",
                        "Refresh token owner is not available"
                ));

        // Выпускаем новый access token с тем же базовым набором claims,
        // что и при обычном логине.
        String newAccessToken = jwtTokenProviderRS.createAccessToken(
                email,
                accessTokenClaimsFactory.buildClaims(
                        authContext.userId(),
                        authContext.safeMode(),
                        authContext.roles(),
                        refreshToken.getId()
                )
        );

        // Ротируем refresh token, чтобы старое значение больше нельзя было использовать.
        RefreshToken newRefreshToken = refreshTokenService.rotateRefreshToken(
                refreshToken,
                request.getHeader(HttpHeaders.USER_AGENT)
        );
        cookieUtil.addRefreshTokenCookie(request, response, newRefreshToken.getToken());

        return ResponseEntity.ok(Map.of(ACCESS_TOKEN_RESPONSE_KEY, newAccessToken));
    }

    /**
     * Завершает пользовательскую сессию.
     */
    @PostMapping("/logout")
    public ResponseEntity<?> logout(HttpServletRequest request, HttpServletResponse response) {
        String refreshTokenValue = cookieUtil.getRefreshTokenFromCookie(request);

        // Logout делаем идемпотентным:
        // если токен уже отсутствует или неактуален, cookie всё равно очищаем.
        refreshTokenService.invalidate(refreshTokenValue);
        cookieUtil.clearRefreshTokenCookie(request, response);

        return ResponseEntity.noContent().build();
    }

    /**
     * Собирает claims для login-сценария.
     *
     * <p>Приоритет такой:
     * сначала используем уже загруженный custom principal,
     * а защитный путь через БД оставляем только как защитный вариант.</p>
     */
    private Map<String, Object> resolveLoginClaims(Object principal, String email) {
        return resolveLoginClaims(principal, email, null);
    }

    /**
     * Собирает claims для login-сценария с optional session_id.
     */
    private Map<String, Object> resolveLoginClaims(Object principal, String email, UUID sessionId) {
        if (principal instanceof UserSecurityPrincipal userSecurityPrincipal) {
            return accessTokenClaimsFactory.buildClaims(
                    userSecurityPrincipal.getUserId(),
                    userSecurityPrincipal.isSafeMode(),
                    accessTokenClaimsFactory.serializeAuthorities(userSecurityPrincipal.getAuthorities()),
                    sessionId
            );
        }

        return findAuthContext(email)
                .map(context -> accessTokenClaimsFactory.buildClaims(
                        context.userId(),
                        context.safeMode(),
                        context.roles(),
                        sessionId
                ))
                .orElse(null);
    }

    /**
     * Достаёт доменный auth-контекст пользователя по email.
     *
     * <p>Этот путь нужен в первую очередь для refresh,
     * где у нас уже нет custom principal от login-операции.</p>
     */
    private Optional<AuthContext> findAuthContext(String email) {
        return findAuthenticatedUser(email)
                .map(appUser -> new AuthContext(
                        appUser.getId(),
                        appUser.isSafeMode(),
                        accessTokenClaimsFactory.extractRoles(appUser)
                ));
    }

    private Optional<AppUser> findAuthenticatedUser(String email) {
        String normalizedEmail = normalizeLookupEmail(email);
        if (normalizedEmail == null) {
            return Optional.empty();
        }

        return whoRepository.findByEmail(normalizedEmail)
                .map(who -> {
                    AppUser appUser = who.getAppUser();
                    if (appUser == null || appUser.getId() == null) {
                        return null;
                    }
                    return appUser;
                });
    }

    private String normalizeLookupEmail(String email) {
        if (email == null) {
            return null;
        }

        String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);
        return normalizedEmail.isBlank() ? null : normalizedEmail;
    }

    /**
     * Минимальный auth-контекст, который нужен refresh flow.
     */
    private record AuthContext(UUID userId, boolean safeMode, List<String> roles) {}
}
