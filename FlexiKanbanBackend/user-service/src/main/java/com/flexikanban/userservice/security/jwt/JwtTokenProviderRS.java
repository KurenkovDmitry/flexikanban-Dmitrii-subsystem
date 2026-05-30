package com.flexikanban.userservice.security.jwt;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jws;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.JwtParser;
import io.jsonwebtoken.Jwts;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

import java.security.PublicKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;

/**
 * Главный фасад JWT-слоя user-service.
 *
 * <p>Класс собирает key material из конфигурации, выдаёт новые access/refresh токены,
 * публикует active JWK/JWKS и проверяет входящие JWT по `kid` с поддержкой legacy keys.</p>
 */
@Slf4j
@Component
public class JwtTokenProviderRS {

    /**
     * Имя JWT header-поля с идентификатором ключа.
     */
    private static final String KEY_ID_HEADER = "kid";

    /**
     * Локальный ObjectMapper только для чтения JWT header до валидации подписи.
     */
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    /**
     * Срок жизни access token в миллисекундах.
     */
    @Value("${jwt.access-token.expiration-ms}")
    private long accessValidityMs;

    /**
     * Срок жизни refresh token в миллисекундах.
     */
    @Value("${jwt.refresh-token.expiration-ms}")
    private long refreshValidityMs;

    /**
     * Resource с PEM приватного ключа для подписи новых JWT.
     */
    @Value("${jwt.keys.private}")
    private Resource privateKeyPem;

    /**
     * Resource с PEM публичного ключа, соответствующего активному приватному ключу.
     */
    @Value("${jwt.keys.public}")
    private Resource publicKeyPem;

    /**
     * Значение claim `iss`, обязательное и для выдачи, и для последующей проверки токена.
     */
    @Value("${jwt.issuer:http://user-service:8080}")
    private String issuer;

    /**
     * Значение claim `aud`, обязательное и для выдачи, и для последующей проверки токена.
     */
    @Value("${jwt.audience:flexikanban-services}")
    private String audience;

    /**
     * Явно заданный `kid` активного ключа. Если пусто, вычисляется из public key.
     */
    @Value("${jwt.key-id:}")
    private String configuredKeyId;

    /**
     * CSV-список legacy/public verification keys для ротации и чтения старых токенов.
     */
    @Value("${jwt.keys.additional-public:}")
    private String additionalPublicKeyLocations;

    /**
     * CSV-список `kid` для additional public keys. Пустая позиция означает auto-generated `kid`.
     */
    @Value("${jwt.additional-key-ids:}")
    private String additionalConfiguredKeyIds;

    /**
     * Активный public key для обратной совместимости с токенами без `kid`.
     */
    private PublicKey publicKey;

    /**
     * `kid` активного signing key.
     */
    private String keyId;

    /**
     * Lookup-таблица всех известных verification keys по `kid`.
     */
    private Map<String, PublicKey> publicKeysById = Map.of();

    /**
     * Готовый JWKS-снимок для отдачи наружу без пересборки на каждый запрос.
     */
    private List<Map<String, Object>> jwks = List.of();

    /**
     * Выделенный генератор access/refresh JWT на уже загруженном private key.
     */
    private JwtTokenGenerator tokenGenerator;

    /**
     * Публикатор active JWK/JWKS на основе уже загруженного key set.
     */
    private JwtJwkPublisher jwkPublisher;

    /**
     * Инициализирует JWT-фасад после загрузки Spring-конфига.
     */
    @jakarta.annotation.PostConstruct
    void init() throws Exception {
        normalizeAndValidateConfiguration();

        try {
            // Сначала собираем весь key material одним шагом:
            // active key, legacy verification keys и рассчитанные kid должны появиться согласованно.
            JwtKeyMaterial loadedKeyMaterial = new JwtKeyMaterialLoader().load(
                    privateKeyPem,
                    publicKeyPem,
                    configuredKeyId,
                    additionalPublicKeyLocations,
                    additionalConfiguredKeyIds
            );

            this.publicKey = loadedKeyMaterial.activePublicKey();
            this.keyId = loadedKeyMaterial.activeKeyId();
            this.publicKeysById = loadedKeyMaterial.publicKeysById();
            this.jwkPublisher = new JwtJwkPublisher(loadedKeyMaterial.orderedPublicKeys());
            this.jwks = jwkPublisher.getJwks();
            this.tokenGenerator = new JwtTokenGenerator(
                    loadedKeyMaterial.privateKey(),
                    keyId,
                    issuer,
                    audience,
                    accessValidityMs,
                    refreshValidityMs
            );

            log.info(
                    "JWT provider initialized: issuer={}, audience={}, activeKid={}, publishedJwksCount={}, privateKeyResource={}, publicKeyResource={}",
                    issuer,
                    audience,
                    keyId,
                    jwks.size(),
                    describeResource(privateKeyPem),
                    describeResource(publicKeyPem)
            );
        } catch (Exception ex) {
            log.error(
                    "JWT provider initialization failed: privateKeyResource={}, publicKeyResource={}, reason={}",
                    describeResource(privateKeyPem),
                    describeResource(publicKeyPem),
                    ex.getClass().getSimpleName()
            );
            throw ex;
        }
    }

    /**
     * Выпускает access token со стандартным временем жизни из конфига.
     */
    public String createAccessToken(String subject, Map<String, Object> claims) {
        return tokenGenerator.createAccessToken(subject, claims);
    }

    /**
     * Выпускает access token с явно заданным временем истечения.
     */
    public String createAccessToken(String subject, Map<String, Object> claims, Instant expiresAt) {
        return tokenGenerator.createAccessToken(subject, claims, expiresAt);
    }

    /**
     * Выпускает refresh token для указанного subject и уже известного token id.
     */
    public String createRefreshToken(String subject, String tokenId) {
        return tokenGenerator.createRefreshToken(subject, tokenId);
    }

    /**
     * Полностью валидирует JWT и возвращает проверенные claims.
     */
    public Jws<Claims> parse(String token) {
        String normalizedToken = requireNonBlank(token, "JWT token не должен быть пустым");
        // kid читаем из header без доверия к payload:
        // это нужно только для выбора public key перед полной проверкой подписи.
        String tokenKeyId = extractKeyIdFromTokenHeader(normalizedToken);
        PublicKey verificationKey = resolveVerificationKey(tokenKeyId);
        return buildParser(verificationKey).parseClaimsJws(normalizedToken);
    }

    /**
     * Строит parser с общими ограничениями issuer/audience и выбранным verification key.
     */
    private JwtParser buildParser(PublicKey verificationKey) {
        return Jwts.parserBuilder()
                .setSigningKey(verificationKey)
                .requireIssuer(issuer)
                .requireAudience(audience)
                .build();
    }

    /**
     * Возвращает `sub` из валидного токена.
     */
    public String getSubject(String token) {
        return parse(token).getBody().getSubject();
    }

    /**
     * Возвращает `jti` из валидного токена.
     */
    public String getTokenId(String token) {
        return parse(token).getBody().getId();
    }

    /**
     * Возвращает настроенный issuer.
     */
    public String getIssuer() {
        return issuer;
    }

    /**
     * Возвращает настроенный audience.
     */
    public String getAudience() {
        return audience;
    }

    /**
     * Возвращает `kid` активного signing key.
     */
    public String getKeyId() {
        return keyId;
    }

    /**
     * Возвращает active JWK для OIDC/JWKS-контрактов.
     */
    public Map<String, Object> getJwk() {
        return jwkPublisher.getActiveJwk();
    }

    /**
     * Возвращает полный JWKS-снимок со всеми verification keys.
     */
    public List<Map<String, Object>> getJwks() {
        return jwks;
    }

    /**
     * Возвращает active RSA public key в типизированном виде.
     */
    public RSAPublicKey getRsaPublicKey() {
        return jwkPublisher.getActiveRsaPublicKey();
    }

    /**
     * Выбирает verification key по `kid`, сохраняя fallback для старых токенов без header `kid`.
     */
    private PublicKey resolveVerificationKey(String tokenKeyId) {
        if (tokenKeyId.isBlank()) {
            // Для старых токенов без kid держим обратную совместимость:
            // пробуем активный ключ вместо немедленного reject.
            return publicKey;
        }

        PublicKey verificationKey = publicKeysById.get(tokenKeyId);
        if (verificationKey == null) {
            throw new JwtException("Unknown JWT key id: " + tokenKeyId);
        }
        return verificationKey;
    }

    /**
     * Извлекает `kid` только из JWT header, не трогая payload до проверки подписи.
     */
    private String extractKeyIdFromTokenHeader(String token) {
        try {
            String[] tokenParts = token.split("\\.");
            if (tokenParts.length < 2) {
                throw new JwtException("Malformed JWT token");
            }

            // Разбираем только header-часть JWT.
            // До валидации подписи это максимум "подсказка", а не доверенные данные пользователя.
            byte[] headerBytes = Base64.getUrlDecoder().decode(tokenParts[0]);
            @SuppressWarnings("unchecked")
            Map<String, Object> header = OBJECT_MAPPER.readValue(headerBytes, Map.class);
            Object rawKeyId = header.get(KEY_ID_HEADER);
            return rawKeyId == null ? "" : rawKeyId.toString().trim();
        } catch (JwtException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new JwtException("Unable to read JWT header", ex);
        }
    }

    /**
     * Нормализует и валидирует обязательный JWT-конфиг до первой работы с ключами.
     */
    private void normalizeAndValidateConfiguration() {
        issuer = requireNonBlank(issuer, "jwt.issuer не должен быть пустым");
        audience = requireNonBlank(audience, "jwt.audience не должен быть пустым");
        validatePositiveDuration(accessValidityMs, "jwt.access-token.expiration-ms");
        validatePositiveDuration(refreshValidityMs, "jwt.refresh-token.expiration-ms");

        if (privateKeyPem == null || !privateKeyPem.exists()) {
            throw new IllegalStateException("JWT private key resource is not configured");
        }
        if (publicKeyPem == null || !publicKeyPem.exists()) {
            throw new IllegalStateException("JWT public key resource is not configured");
        }
    }

    /**
     * Проверяет, что строковый конфиг не пустой, и возвращает trimmed значение.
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

    /**
     * Даёт безопасное строковое описание Spring Resource для логов и ошибок инициализации.
     */
    private static String describeResource(Resource resource) {
        if (resource == null) {
            return "null";
        }
        return resource.getDescription();
    }
}
