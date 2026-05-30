package com.flexikanban.userservice.controller;

import com.flexikanban.userservice.security.jwt.JwtTokenProviderRS;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Контроллер, публикующий discovery metadata и JWKS.
 */
@RestController
@RequiredArgsConstructor
public class OidcDiscoveryController {

    private static final String KEYS_RESPONSE_KEY = "keys";
    private static final String ISSUER_FIELD = "issuer";
    private static final String JWKS_URI_FIELD = "jwks_uri";
    private static final String TOKEN_ENDPOINT_FIELD = "token_endpoint";
    private static final String INTROSPECTION_ENDPOINT_FIELD = "introspection_endpoint";
    private static final String INTROSPECTION_AUTH_METHODS_FIELD = "introspection_endpoint_auth_methods_supported";
    private static final String AUDIENCES_SUPPORTED_FIELD = "audiences_supported";
    private static final String GRANT_TYPES_SUPPORTED_FIELD = "grant_types_supported";
    private static final String RESPONSE_TYPES_SUPPORTED_FIELD = "response_types_supported";
    private static final String SUBJECT_TYPES_SUPPORTED_FIELD = "subject_types_supported";
    private static final String SIGNING_ALGORITHMS_FIELD = "id_token_signing_alg_values_supported";
    private static final String CLAIMS_SUPPORTED_FIELD = "claims_supported";

    private static final String JWKS_PATH = "/.well-known/jwks.json";
    private static final String LOGIN_ENDPOINT_PATH = "/api/users/auth/login";
    private static final String INTROSPECTION_ENDPOINT_PATH = "/oauth2/introspect";

    private static final List<String> SUPPORTED_INTROSPECTION_AUTH_METHODS = List.of("client_secret_basic", "client_secret_post");
    private static final List<String> SUPPORTED_GRANT_TYPES = List.of("password", "refresh_token");
    private static final List<String> SUPPORTED_RESPONSE_TYPES = List.of("token");
    private static final List<String> SUPPORTED_SUBJECT_TYPES = List.of("public");
    private static final List<String> SUPPORTED_SIGNING_ALGORITHMS = List.of("RS256");
    private static final List<String> SUPPORTED_CLAIMS = List.of(
            "sub", "iss", "aud", "exp", "iat", "jti",
            "user_id", "safe_mode", "roles"
    );

    private final JwtTokenProviderRS jwtTokenProviderRS;

    /**
     * Возвращает OpenID discovery document.
     */
    @GetMapping("/.well-known/openid-configuration")
    public Map<String, Object> openidConfiguration() {
        return authorizationServerMetadata();
    }

    /**
     * Возвращает OAuth authorization server metadata.
     */
    @GetMapping("/.well-known/oauth-authorization-server")
    public Map<String, Object> oauthAuthorizationServerMetadata() {
        return authorizationServerMetadata();
    }

    /**
     * Возвращает весь актуальный JWKS-набор.
     *
     * <p>Первым элементом идёт активный signing key,
     * дальше при необходимости публикуются legacy public key для ротации.</p>
     */
    @GetMapping(JWKS_PATH)
    public Map<String, Object> jwks() {
        return Map.of(KEYS_RESPONSE_KEY, jwtTokenProviderRS.getJwks());
    }

    /**
     * Собирает единый metadata-ответ для discovery endpoint-ов.
     */
    private Map<String, Object> authorizationServerMetadata() {
        String issuer = normalizeAndRequireIssuer(jwtTokenProviderRS.getIssuer());
        String jwksUri = issuer + JWKS_PATH;

        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put(ISSUER_FIELD, issuer);
        metadata.put(JWKS_URI_FIELD, jwksUri);
        metadata.put(TOKEN_ENDPOINT_FIELD, issuer + LOGIN_ENDPOINT_PATH);
        metadata.put(INTROSPECTION_ENDPOINT_FIELD, issuer + INTROSPECTION_ENDPOINT_PATH);
        metadata.put(INTROSPECTION_AUTH_METHODS_FIELD, SUPPORTED_INTROSPECTION_AUTH_METHODS);
        metadata.put(AUDIENCES_SUPPORTED_FIELD, List.of(jwtTokenProviderRS.getAudience()));
        metadata.put(GRANT_TYPES_SUPPORTED_FIELD, SUPPORTED_GRANT_TYPES);
        metadata.put(RESPONSE_TYPES_SUPPORTED_FIELD, SUPPORTED_RESPONSE_TYPES);
        metadata.put(SUBJECT_TYPES_SUPPORTED_FIELD, SUPPORTED_SUBJECT_TYPES);
        metadata.put(SIGNING_ALGORITHMS_FIELD, SUPPORTED_SIGNING_ALGORITHMS);
        metadata.put(CLAIMS_SUPPORTED_FIELD, SUPPORTED_CLAIMS);
        return metadata;
    }

    /**
     * Нормализует issuer и не даёт контроллеру молча работать с пустым значением.
     */
    private String normalizeAndRequireIssuer(String issuer) {
        if (issuer == null) {
            throw new IllegalStateException("jwt.issuer must not be null");
        }

        String normalized = issuer.trim();
        while (normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }

        if (normalized.isBlank()) {
            throw new IllegalStateException("jwt.issuer must not be blank");
        }

        return normalized;
    }
}
