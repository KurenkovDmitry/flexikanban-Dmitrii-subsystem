package com.flexikanban.userservice.controller;

import com.flexikanban.userservice.security.jwt.JwtTokenProviderRS;
import com.flexikanban.userservice.service.TrustedClientService;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jws;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Контроллер introspection для доверенных сервисных клиентов.
 */
@Slf4j
@RestController
@RequestMapping("/oauth2")
@RequiredArgsConstructor
public class TokenIntrospectionController {

    private static final String ACTIVE_FIELD = "active";
    private static final String TOKEN_TYPE_FIELD = "token_type";
    private static final String TOKEN_TYPE_VALUE = "Bearer";
    private static final String SUBJECT_FIELD = "sub";
    private static final String ISSUER_FIELD = "iss";
    private static final String AUDIENCE_FIELD = "aud";
    private static final String EXPIRES_AT_FIELD = "exp";
    private static final String ISSUED_AT_FIELD = "iat";
    private static final String TOKEN_ID_FIELD = "jti";
    private static final String USER_ID_FIELD = "user_id";
    private static final String SAFE_MODE_FIELD = "safe_mode";
    private static final String ROLES_FIELD = "roles";
    private static final String ACT_AS_FIELD = "act_as";
    private static final String IMPERSONATED_BY_FIELD = "impersonated_by";
    private static final String IMPERSONATION_EXPIRES_AT_FIELD = "impersonation_expires_at";
    private static final String DELETE_ACCESS_FIELD = "delete_access";
    private static final String DELETE_ACCESS_EXPIRES_AT_FIELD = "delete_access_expires_at";
    private static final String TOKEN_PURPOSE_FIELD = "token_purpose";

    private static final String BASIC_SCHEME_PREFIX = "Basic ";
    private static final String BASIC_REALM_HEADER = "Basic realm=\"token-introspection\"";
    private static final String INVALID_CLIENT_ERROR = "invalid_client";
    private static final String INVALID_REQUEST_ERROR = "invalid_request";

    private final TrustedClientService trustedClientService;
    private final JwtTokenProviderRS jwtTokenProviderRS;

    /**
     * Выполняет introspection access token.
     */
    @PostMapping("/introspect")
    public ResponseEntity<?> introspect(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @RequestParam(name = "token", required = false) String token,
            @RequestParam(name = "client_id", required = false) String clientId,
            @RequestParam(name = "client_secret", required = false) String clientSecret
    ) {
        ClientCredentials credentials = resolveCredentials(authorization, clientId, clientSecret);

        // Если credentials отсутствуют или не прошли проверку,
        // не раскрываем детали и возвращаем стандартный invalid_client.
        if (credentials == null || !authenticateClient(credentials)) {
            return unauthorizedClient();
        }

        String rawToken = token == null ? "" : token.trim();
        if (!StringUtils.hasText(rawToken)) {
            log.warn("Introspection rejected: token parameter is missing for clientId={}", credentials.clientId());
            return ResponseEntity.badRequest().body(Map.of(
                    "error", INVALID_REQUEST_ERROR,
                    "error_description", "token is required"
            ));
        }

        try {
            // parse(...) выполняет проверку подписи, issuer/audience и срока действия.
            Jws<Claims> claimsJws = jwtTokenProviderRS.parse(rawToken);
            Map<String, Object> response = activeResponse(claimsJws.getBody());

            log.info(
                    "Introspection succeeded: clientId={}, subject={}, tokenId={}",
                    credentials.clientId(),
                    claimsJws.getBody().getSubject(),
                    claimsJws.getBody().getId()
            );
            return ResponseEntity.ok(response);
        } catch (JwtException | IllegalArgumentException ex) {
            // Для валидного trusted client-а невалидный токен — это не 401,
            // а обычный introspection-ответ с active=false.
            log.info("Introspection returned inactive token for clientId={}", credentials.clientId());
            return ResponseEntity.ok(Map.of(ACTIVE_FIELD, false));
        }
    }

    /**
     * Возвращает стандартный ответ invalid_client.
     */
    private ResponseEntity<Map<String, Object>> unauthorizedClient() {
        return ResponseEntity.status(401)
                .header(HttpHeaders.WWW_AUTHENTICATE, BASIC_REALM_HEADER)
                .body(Map.of(
                        "error", INVALID_CLIENT_ERROR,
                        "error_description", "client authentication failed"
                ));
    }

    /**
     * Проверяет trusted client через специализированный сервис.
     */
    private boolean authenticateClient(ClientCredentials credentials) {
        try {
            boolean authenticated = trustedClientService.authenticateForIntrospection(
                    credentials.clientId(),
                    credentials.clientSecret()
            );

            if (!authenticated) {
                log.warn("Introspection client authentication failed: clientId={}", credentials.clientId());
            }
            return authenticated;
        } catch (IllegalArgumentException ex) {
            log.warn("Introspection client authentication rejected due to invalid input: clientId={}", credentials.clientId());
            return false;
        }
    }

    /**
     * Определяет client credentials из Basic auth или request parameters.
     */
    private ClientCredentials resolveCredentials(String authorization, String clientId, String clientSecret) {
        ClientCredentials fromBasic = parseBasicAuthorization(authorization);
        if (fromBasic != null) {
            return fromBasic;
        }

        String normalizedId = clientId == null ? "" : clientId.trim();
        String normalizedSecret = clientSecret == null ? "" : clientSecret.trim();
        if (!normalizedId.isEmpty() && !normalizedSecret.isEmpty()) {
            return new ClientCredentials(normalizedId, normalizedSecret);
        }

        return null;
    }

    /**
     * Извлекает clientId/clientSecret из Basic Authorization.
     */
    private ClientCredentials parseBasicAuthorization(String authorization) {
        if (!StringUtils.hasText(authorization)
                || !authorization.regionMatches(true, 0, BASIC_SCHEME_PREFIX, 0, BASIC_SCHEME_PREFIX.length())) {
            return null;
        }

        try {
            byte[] decoded = Base64.getDecoder().decode(authorization.substring(BASIC_SCHEME_PREFIX.length()).trim());
            String value = new String(decoded, StandardCharsets.UTF_8);

            int separator = value.indexOf(':');
            if (separator <= 0) {
                return null;
            }

            String clientId = value.substring(0, separator).trim();
            String clientSecret = value.substring(separator + 1).trim();
            if (clientId.isEmpty() || clientSecret.isEmpty()) {
                return null;
            }

            return new ClientCredentials(clientId, clientSecret);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    /**
     * Строит положительный introspection response.
     */
    private Map<String, Object> activeResponse(Claims claims) {
        Map<String, Object> response = new LinkedHashMap<>();
        response.put(ACTIVE_FIELD, true);
        response.put(TOKEN_TYPE_FIELD, TOKEN_TYPE_VALUE);
        response.put(SUBJECT_FIELD, claims.getSubject());
        response.put(ISSUER_FIELD, claims.getIssuer());
        response.put(AUDIENCE_FIELD, claims.getAudience());
        response.put(EXPIRES_AT_FIELD, claims.getExpiration() == null ? null : claims.getExpiration().toInstant().getEpochSecond());
        response.put(ISSUED_AT_FIELD, claims.getIssuedAt() == null ? null : claims.getIssuedAt().toInstant().getEpochSecond());
        response.put(TOKEN_ID_FIELD, claims.getId());
        response.put(USER_ID_FIELD, claims.get(USER_ID_FIELD));
        response.put(SAFE_MODE_FIELD, claims.get(SAFE_MODE_FIELD));

        List<String> roles = normalizeRoles(claims.get(ROLES_FIELD));
        if (!roles.isEmpty()) {
            response.put(ROLES_FIELD, roles);
        }

        // Если introspection проверяет impersonation token,
        // downstream-сервисам полезно явно видеть этот признак и связанные ограничения.
        putIfPresent(response, ACT_AS_FIELD, claims.get(ACT_AS_FIELD));
        putIfPresent(response, IMPERSONATED_BY_FIELD, claims.get(IMPERSONATED_BY_FIELD));
        putIfPresent(response, IMPERSONATION_EXPIRES_AT_FIELD, claims.get(IMPERSONATION_EXPIRES_AT_FIELD));
        putIfPresent(response, DELETE_ACCESS_FIELD, claims.get(DELETE_ACCESS_FIELD));
        putIfPresent(response, DELETE_ACCESS_EXPIRES_AT_FIELD, claims.get(DELETE_ACCESS_EXPIRES_AT_FIELD));
        putIfPresent(response, TOKEN_PURPOSE_FIELD, claims.get(TOKEN_PURPOSE_FIELD));
        return response;
    }

    /**
     * Добавляет поле в ответ только если значение действительно присутствует.
     */
    private void putIfPresent(Map<String, Object> response, String key, Object value) {
        if (value != null) {
            response.put(key, value);
        }
    }

    /**
     * Нормализует roles claim к списку строковых ролей.
     */
    private List<String> normalizeRoles(Object rawRoles) {
        if (!(rawRoles instanceof Collection<?> collection)) {
            return List.of();
        }

        List<String> roles = new ArrayList<>();
        for (Object item : collection) {
            if (item instanceof Map<?, ?> map) {
                Object authority = map.get("authority");
                if (authority != null) {
                    roles.add(String.valueOf(authority));
                }
                continue;
            }

            if (item != null) {
                roles.add(String.valueOf(item));
            }
        }

        return roles;
    }

    /**
     * Минимальная структура client credentials.
     */
    private record ClientCredentials(String clientId, String clientSecret) {}
}
