package com.flexikanban.userservice.security.jwt;

import io.jsonwebtoken.JwtBuilder;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;

import java.security.PrivateKey;
import java.time.Instant;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Низкоуровневый генератор access/refresh JWT на уже загруженном private key.
 *
 * <p>Класс не занимается чтением конфигурации или валидацией входящих токенов:
 * его зона ответственности только сборка и подпись новых JWT.</p>
 */
final class JwtTokenGenerator {

    /**
     * Имя JWT header-поля с идентификатором signing key.
     */
    private static final String KEY_ID_HEADER = "kid";

    /**
     * Набор reserved JWT claims, которые нельзя переопределить через custom claims map.
     */
    private static final Set<String> RESERVED_CLAIMS = Set.of(
            "sub",
            "iss",
            "aud",
            "exp",
            "iat",
            "jti",
            "nbf"
    );

    /**
     * Приватный ключ для подписи JWT.
     */
    private final PrivateKey privateKey;

    /**
     * `kid`, который будет записан в header каждого нового JWT.
     */
    private final String keyId;

    /**
     * Значение issuer для новых токенов.
     */
    private final String issuer;

    /**
     * Значение audience для новых токенов.
     */
    private final String audience;

    /**
     * Срок жизни access token в миллисекундах.
     */
    private final long accessValidityMs;

    /**
     * Срок жизни refresh token в миллисекундах.
     */
    private final long refreshValidityMs;

    /**
     * Создаёт генератор на уже подготовленном key material и нормализованном конфиге.
     */
    JwtTokenGenerator(
            PrivateKey privateKey,
            String keyId,
            String issuer,
            String audience,
            long accessValidityMs,
            long refreshValidityMs
    ) {
        this.privateKey = privateKey;
        this.keyId = keyId;
        this.issuer = issuer;
        this.audience = audience;
        this.accessValidityMs = accessValidityMs;
        this.refreshValidityMs = refreshValidityMs;
    }

    /**
     * Выпускает access token со стандартным временем жизни из конфига.
     */
    String createAccessToken(String subject, Map<String, Object> claims) {
        validatePositiveDuration(accessValidityMs, "jwt.access-token.expiration-ms");
        Instant now = Instant.now();
        return createAccessToken(subject, claims, now.plusMillis(accessValidityMs));
    }

    /**
     * Выпускает access token с явно заданным expiresAt.
     */
    String createAccessToken(String subject, Map<String, Object> claims, Instant expiresAt) {
        validatePositiveDuration(accessValidityMs, "jwt.access-token.expiration-ms");
        String normalizedSubject = requireNonBlank(subject, "JWT subject не должен быть пустым");
        // Custom claims заранее чистим от стандартных JWT-полей,
        // чтобы внешний код не мог случайно подменить exp/sub/jti через map.
        Map<String, Object> preparedClaims = sanitizeCustomClaims(claims);

        Instant now = Instant.now();
        Instant safeExpiresAt = expiresAt == null ? now.plusMillis(accessValidityMs) : expiresAt;
        if (!safeExpiresAt.isAfter(now)) {
            throw new IllegalArgumentException("expiresAt must be in the future");
        }

        JwtBuilder jwtBuilder = Jwts.builder()
                .setHeaderParam(KEY_ID_HEADER, keyId);

        if (!preparedClaims.isEmpty()) {
            // setClaims вызываем до стандартных полей:
            // ниже они всё равно будут выставлены явно и останутся источником истины.
            jwtBuilder.setClaims(preparedClaims);
        }

        return jwtBuilder
                .setSubject(normalizedSubject)
                .setIssuer(issuer)
                .setAudience(audience)
                .setId(UUID.randomUUID().toString())
                .setIssuedAt(Date.from(now))
                .setExpiration(Date.from(safeExpiresAt))
                .signWith(privateKey, SignatureAlgorithm.RS256)
                .compact();
    }

    /**
     * Выпускает refresh token с переданным `jti`.
     */
    String createRefreshToken(String subject, String tokenId) {
        validatePositiveDuration(refreshValidityMs, "jwt.refresh-token.expiration-ms");
        String normalizedSubject = requireNonBlank(subject, "JWT refresh subject не должен быть пустым");
        String normalizedTokenId = requireNonBlank(tokenId, "JWT refresh tokenId не должен быть пустым");
        Instant now = Instant.now();

        return Jwts.builder()
                .setHeaderParam(KEY_ID_HEADER, keyId)
                .setSubject(normalizedSubject)
                .setId(normalizedTokenId)
                .setIssuer(issuer)
                .setAudience(audience)
                .setIssuedAt(Date.from(now))
                .setExpiration(Date.from(now.plusMillis(refreshValidityMs)))
                .signWith(privateKey, SignatureAlgorithm.RS256)
                .compact();
    }

    /**
     * Убирает пустые/зарезервированные custom claims перед записью в JWT.
     */
    private Map<String, Object> sanitizeCustomClaims(Map<String, Object> claims) {
        if (claims == null || claims.isEmpty()) {
            return Map.of();
        }

        Map<String, Object> sanitizedClaims = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : claims.entrySet()) {
            String claimName = entry.getKey() == null ? "" : entry.getKey().trim();
            if (claimName.isBlank() || RESERVED_CLAIMS.contains(claimName) || entry.getValue() == null) {
                continue;
            }
            sanitizedClaims.put(claimName, entry.getValue());
        }
        return sanitizedClaims;
    }

    /**
     * Проверяет, что обязательная строка не пустая, и возвращает trimmed значение.
     */
    private static String requireNonBlank(String value, String errorMessage) {
        String normalizedValue = value == null ? "" : value.trim();
        if (normalizedValue.isBlank()) {
            throw new IllegalArgumentException(errorMessage);
        }
        return normalizedValue;
    }

    /**
     * Проверяет, что срок жизни токена положительный.
     */
    private static void validatePositiveDuration(long durationMs, String propertyName) {
        if (durationMs <= 0) {
            throw new IllegalStateException(propertyName + " must be positive");
        }
    }
}
