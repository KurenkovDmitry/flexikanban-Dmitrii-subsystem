package com.flexikanban.userservice.controller;

import com.flexikanban.userservice.dto.ForgotPasswordRequest;
import com.flexikanban.userservice.dto.RegisterRequest;
import com.flexikanban.userservice.dto.RegisterResponse;
import com.flexikanban.userservice.service.UserService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.util.Locale;

/**
 * Публичный контроллер жизненного цикла аккаунта:
 * регистрация, подтверждение email и forgot-password.
 */
@Slf4j
@RestController
@RequestMapping("/api/users")
public class UserController {

    private static final String CONFIRMED_QUERY_PARAM = "confirmed";
    private static final String REASON_QUERY_PARAM = "reason";
    private static final String CONFIRMED_SUCCESS_VALUE = "1";
    private static final String CONFIRMED_FAILURE_VALUE = "0";

    private static final String TOKEN_NOT_FOUND_REASON = "TOKEN_NOT_FOUND";
    private static final String TOKEN_ALREADY_CONFIRMED_REASON = "TOKEN_ALREADY_CONFIRMED";
    private static final String TOKEN_EXPIRED_REASON = "TOKEN_EXPIRED";
    private static final String CONFIRMATION_FAILED_REASON = "CONFIRMATION_FAILED";

    private final UserService userService;
    private final URI confirmRedirectBaseUri;

    /**
     * Конструктор контроллера.
     *
     * <p>Здесь же валидируем redirect URL,
     * чтобы сервис не работал с некорректной или опасной конфигурацией.</p>
     */
    public UserController(
            UserService userService,
            @Value("${user.confirm.redirect-url:http://localhost:5173/}") String confirmRedirectUrl
    ) {
        this.userService = userService;
        this.confirmRedirectBaseUri = validateConfirmRedirectUrl(confirmRedirectUrl);
    }

    /**
     * Регистрирует нового пользователя.
     */
    @PostMapping("/register")
    public ResponseEntity<?> register(@RequestBody RegisterRequest request) {
        try {
            userService.register(request);
            return ResponseEntity.ok(RegisterResponse.pendingEmailConfirmation());
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(ex.getMessage());
        } catch (IllegalStateException ex) {
            return ResponseEntity.status(409).body(ex.getMessage());
        }
    }

    /**
     * Подтверждает email пользователя и перенаправляет его на frontend.
     *
     * <p>В query-параметр `reason` теперь уходит не сырой текст исключения,
     * а стабильный безопасный код причины.</p>
     */
    @GetMapping("/confirm")
    public ResponseEntity<Void> confirm(@RequestParam("token") String token) {
        try {
            userService.confirmToken(token);
            return ResponseEntity.status(HttpStatus.FOUND)
                    .location(buildConfirmRedirect(CONFIRMED_SUCCESS_VALUE, null))
                    .build();
        } catch (IllegalStateException ex) {
            return ResponseEntity.status(HttpStatus.FOUND)
                    .location(buildConfirmRedirect(CONFIRMED_FAILURE_VALUE, mapConfirmationReason(ex)))
                    .build();
        }
    }

    /**
     * Инициирует forgot-password flow.
     *
     * <p>Снаружи endpoint всегда отвечает одинаково успешно,
     * чтобы не раскрывать существование или состояние аккаунта.</p>
     */
    @PostMapping("/forgot-password")
    public ResponseEntity<?> forgotPassword(@RequestBody(required = false) ForgotPasswordRequest request) {
        try {
            String email = request == null ? null : request.getEmail();
            userService.forgotPassword(email);
        } catch (RuntimeException ex) {
            // Намеренно скрываем детали от внешнего клиента,
            // но оставляем запись в логах для серверной диагностики.
            log.warn("Forgot-password finished with hidden outcome for email={}", maskEmail(request == null ? null : request.getEmail()));
        }

        return ResponseEntity.ok().build();
    }

    /**
     * Формирует redirect URL после подтверждения email.
     */
    private URI buildConfirmRedirect(String confirmedValue, String reasonCode) {
        UriComponentsBuilder builder = UriComponentsBuilder.fromUri(confirmRedirectBaseUri)
                .replaceQueryParam(CONFIRMED_QUERY_PARAM, confirmedValue);

        // reason добавляем только для неуспешного сценария,
        // чтобы не раздувать успешный redirect лишними параметрами.
        if (reasonCode != null && !reasonCode.isBlank()) {
            builder.replaceQueryParam(REASON_QUERY_PARAM, reasonCode);
        } else {
            builder.replaceQueryParam(REASON_QUERY_PARAM);
        }

        return builder.build().encode().toUri();
    }

    /**
     * Валидирует redirect URL из конфигурации.
     */
    private URI validateConfirmRedirectUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            throw new IllegalStateException("user.confirm.redirect-url must not be blank");
        }

        URI uri = URI.create(rawUrl.trim());

        // Для внешнего redirect-а разрешаем только обычные http/https URL.
        String scheme = uri.getScheme();
        if (scheme == null || (!scheme.equalsIgnoreCase("http") && !scheme.equalsIgnoreCase("https"))) {
            throw new IllegalStateException("user.confirm.redirect-url must use http or https scheme");
        }

        // user-info в redirect URL нам не нужен и только увеличивает риск ошибок конфигурации.
        if (uri.getUserInfo() != null && !uri.getUserInfo().isBlank()) {
            throw new IllegalStateException("user.confirm.redirect-url must not contain user info");
        }

        return uri;
    }

    /**
     * Маппит внутренние сообщения сервиса в стабильные наружные коды.
     */
    private String mapConfirmationReason(IllegalStateException ex) {
        String message = ex.getMessage() == null ? "" : ex.getMessage().trim().toLowerCase(Locale.ROOT);
        if (message.contains("не найден")) {
            return TOKEN_NOT_FOUND_REASON;
        }
        if (message.contains("уже подтвержд")) {
            return TOKEN_ALREADY_CONFIRMED_REASON;
        }
        if (message.contains("истёк") || message.contains("истек")) {
            return TOKEN_EXPIRED_REASON;
        }
        return CONFIRMATION_FAILED_REASON;
    }

    /**
     * Маскирует email для логов, чтобы не светить его целиком.
     */
    private String maskEmail(String email) {
        if (email == null || email.isBlank()) {
            return "";
        }
        String normalized = email.trim();
        int atIndex = normalized.indexOf('@');
        if (atIndex <= 1) {
            return "***";
        }
        return normalized.charAt(0) + "***" + normalized.substring(atIndex);
    }
}
