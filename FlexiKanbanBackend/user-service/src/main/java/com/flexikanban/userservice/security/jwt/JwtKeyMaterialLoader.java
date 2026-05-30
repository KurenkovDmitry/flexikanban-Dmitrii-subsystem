package com.flexikanban.userservice.security.jwt;

import io.jsonwebtoken.io.Decoders;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.core.io.Resource;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Загрузчик JWT key material из PEM-ресурсов и строкового конфига.
 *
 * <p>Класс отвечает только за инфраструктурную часть:
 * чтение PEM, вычисление/нормализацию `kid`, сбор active и legacy public keys
 * в одном согласованном объекте {@link JwtKeyMaterial}.</p>
 */
final class JwtKeyMaterialLoader {

    /**
     * Алгоритм хеширования для auto-generated `kid`.
     */
    private static final String SHA_256_ALGORITHM = "SHA-256";

    /**
     * BEGIN-маркер PEM для приватного PKCS#8-ключа.
     */
    private static final String PRIVATE_KEY_BEGIN_MARKER = "-----BEGIN PRIVATE KEY-----";

    /**
     * END-маркер PEM для приватного PKCS#8-ключа.
     */
    private static final String PRIVATE_KEY_END_MARKER = "-----END PRIVATE KEY-----";

    /**
     * BEGIN-маркер PEM для публичного X509-ключа.
     */
    private static final String PUBLIC_KEY_BEGIN_MARKER = "-----BEGIN PUBLIC KEY-----";

    /**
     * END-маркер PEM для публичного X509-ключа.
     */
    private static final String PUBLIC_KEY_END_MARKER = "-----END PUBLIC KEY-----";

    /**
     * Разделитель CSV-списков в `jwt.keys.additional-public` и `jwt.additional-key-ids`.
     */
    private static final String CSV_SEPARATOR = ",";

    /**
     * Base64url без padding для расчёта совместимого JWK/JWT `kid`.
     */
    private static final Base64.Encoder BASE64_URL_ENCODER = Base64.getUrlEncoder().withoutPadding();

    /**
     * Локальный resource loader для чтения additional public keys по location-строке.
     */
    private static final DefaultResourceLoader RESOURCE_LOADER = new DefaultResourceLoader();

    /**
     * Читает весь JWT key set из активных и legacy PEM-ресурсов.
     */
    JwtKeyMaterial load(
            Resource privateKeyPem,
            Resource publicKeyPem,
            String configuredKeyId,
            String additionalPublicKeyLocations,
            String additionalConfiguredKeyIds
    ) throws Exception {
        PrivateKey privateKey = loadPrivateKey(privateKeyPem);
        PublicKey activePublicKey = loadPublicKey(publicKeyPem);
        // Если kid явно не задан, считаем его из public key.
        // Так ротация не зависит от ручной синхронизации строковых идентификаторов.
        String activeKeyId = resolveKeyId(activePublicKey, configuredKeyId);
        List<JwtNamedPublicKey> orderedPublicKeys = resolveVerificationKeys(
                activePublicKey,
                activeKeyId,
                additionalPublicKeyLocations,
                additionalConfiguredKeyIds
        );

        Map<String, PublicKey> publicKeysById = new LinkedHashMap<>();
        for (JwtNamedPublicKey namedPublicKey : orderedPublicKeys) {
            if (publicKeysById.putIfAbsent(namedPublicKey.keyId(), namedPublicKey.publicKey()) != null) {
                throw new IllegalStateException("Duplicate JWT key id configured: " + namedPublicKey.keyId());
            }
        }

        return new JwtKeyMaterial(
                privateKey,
                activePublicKey,
                activeKeyId,
                publicKeysById,
                orderedPublicKeys
        );
    }

    /**
     * Собирает упорядоченный список verification keys, где первый ключ всегда активный.
     */
    private List<JwtNamedPublicKey> resolveVerificationKeys(
            PublicKey activePublicKey,
            String activeKeyId,
            String additionalPublicKeyLocations,
            String additionalConfiguredKeyIds
    ) throws Exception {
        List<JwtNamedPublicKey> resolvedPublicKeys = new ArrayList<>();
        // Активный signing key всегда идёт первым:
        // этот же порядок потом используется и для JWKS-публикации.
        resolvedPublicKeys.add(new JwtNamedPublicKey(activeKeyId, activePublicKey));

        List<String> additionalKeyLocations = parseConfiguredList(additionalPublicKeyLocations);
        List<String> additionalKeyIds = parseConfiguredListPreservePositions(additionalConfiguredKeyIds);
        if (!additionalKeyIds.isEmpty() && additionalKeyIds.size() != additionalKeyLocations.size()) {
            throw new IllegalStateException(
                    "jwt.additional-key-ids must have the same number of entries as jwt.keys.additional-public"
            );
        }

        for (int index = 0; index < additionalKeyLocations.size(); index++) {
            String keyLocation = additionalKeyLocations.get(index);
            Resource additionalPublicKeyResource = RESOURCE_LOADER.getResource(keyLocation);
            if (!additionalPublicKeyResource.exists()) {
                throw new IllegalStateException("JWT additional public key resource is not configured: " + keyLocation);
            }

            PublicKey additionalPublicKey = loadPublicKey(additionalPublicKeyResource);
            // Пустой элемент в additional-key-ids означает "посчитай kid автоматически именно для этого legacy key".
            String explicitLegacyKeyId = additionalKeyIds.isEmpty() ? "" : additionalKeyIds.get(index);
            String resolvedLegacyKeyId = resolveKeyId(additionalPublicKey, explicitLegacyKeyId);
            resolvedPublicKeys.add(new JwtNamedPublicKey(resolvedLegacyKeyId, additionalPublicKey));
        }

        return List.copyOf(resolvedPublicKeys);
    }

    /**
     * Возвращает явный `kid` из конфига или вычисляет его как sha256(publicKey).
     */
    private String resolveKeyId(PublicKey resolvedPublicKey, String explicitConfiguredKeyId) {
        String explicit = explicitConfiguredKeyId == null ? "" : explicitConfiguredKeyId.trim();
        if (!explicit.isEmpty()) {
            return explicit;
        }

        try {
            MessageDigest digest = MessageDigest.getInstance(SHA_256_ALGORITHM);
            byte[] hash = digest.digest(resolvedPublicKey.getEncoded());
            return BASE64_URL_ENCODER.encodeToString(hash);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 not available for key id calculation", ex);
        }
    }

    /**
     * Разбирает CSV без сохранения пустых значений.
     */
    private List<String> parseConfiguredList(String rawValue) {
        String normalizedValue = rawValue == null ? "" : rawValue.trim();
        if (normalizedValue.isBlank()) {
            return List.of();
        }

        List<String> values = new ArrayList<>();
        for (String rawItem : normalizedValue.split(CSV_SEPARATOR)) {
            String normalizedItem = rawItem == null ? "" : rawItem.trim();
            if (!normalizedItem.isBlank()) {
                values.add(normalizedItem);
            }
        }
        return List.copyOf(values);
    }

    /**
     * Разбирает CSV с сохранением пустых позиций, чтобы явные `kid` не съезжали по индексам.
     */
    private List<String> parseConfiguredListPreservePositions(String rawValue) {
        String normalizedValue = rawValue == null ? "" : rawValue.trim();
        if (normalizedValue.isBlank()) {
            return List.of();
        }

        List<String> values = new ArrayList<>();
        // split(..., -1) нужен специально:
        // иначе пустые позиции потеряются и explicit kid "съедет" на соседний key.
        for (String rawItem : normalizedValue.split(CSV_SEPARATOR, -1)) {
            values.add(rawItem == null ? "" : rawItem.trim());
        }
        return List.copyOf(values);
    }

    /**
     * Загружает RSA private key из PKCS#8 PEM.
     */
    private static PrivateKey loadPrivateKey(Resource pem) throws Exception {
        String pemStr = readPem(pem.getInputStream());
        String base64 = extractPemBody(pemStr, PRIVATE_KEY_BEGIN_MARKER, PRIVATE_KEY_END_MARKER);
        byte[] keyBytes = Decoders.BASE64.decode(base64);
        PKCS8EncodedKeySpec keySpec = new PKCS8EncodedKeySpec(keyBytes);
        KeyFactory keyFactory = KeyFactory.getInstance("RSA");
        return keyFactory.generatePrivate(keySpec);
    }

    /**
     * Загружает RSA public key из X509 PEM.
     */
    private static PublicKey loadPublicKey(Resource pem) throws Exception {
        String pemStr = readPem(pem.getInputStream());
        String base64 = extractPemBody(pemStr, PUBLIC_KEY_BEGIN_MARKER, PUBLIC_KEY_END_MARKER);
        byte[] keyBytes = Decoders.BASE64.decode(base64);
        X509EncodedKeySpec keySpec = new X509EncodedKeySpec(keyBytes);
        KeyFactory keyFactory = KeyFactory.getInstance("RSA");
        return keyFactory.generatePublic(keySpec);
    }

    /**
     * Считывает PEM-файл целиком в строку UTF-8.
     */
    private static String readPem(InputStream inputStream) throws IOException {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream, StandardCharsets.UTF_8))) {
            StringBuilder builder = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                builder.append(line).append('\n');
            }
            return builder.toString();
        }
    }

    /**
     * Извлекает base64-тело PEM между ожидаемыми маркерами.
     */
    private static String extractPemBody(String pemContents, String beginMarker, String endMarker) {
        if (pemContents == null || !pemContents.contains(beginMarker) || !pemContents.contains(endMarker)) {
            throw new IllegalArgumentException("PEM content does not contain expected markers");
        }

        // После удаления PEM-маркеров собираем "чистый" base64 без переводов строк,
        // потому что реальный PEM в конфиге/секретах часто приходит многострочным.
        String base64 = pemContents.replace(beginMarker, "")
                .replace(endMarker, "")
                .replaceAll("\\s", "");
        if (base64.isBlank()) {
            throw new IllegalArgumentException("PEM content is empty after removing markers");
        }
        return base64;
    }
}
