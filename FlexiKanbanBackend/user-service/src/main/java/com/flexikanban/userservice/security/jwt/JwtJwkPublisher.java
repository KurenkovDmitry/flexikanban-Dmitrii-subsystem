package com.flexikanban.userservice.security.jwt;

import java.math.BigInteger;
import java.security.PublicKey;
import java.security.interfaces.RSAPublicKey;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;

/**
 * Публикатор active JWK и полного JWKS на основе уже загруженных public keys.
 *
 * <p>Класс не читает конфиг и не знает про private key:
 * он только превращает ordered RSA public keys в JSON-представление,
 * совместимое с OIDC/JWKS-клиентами.</p>
 */
final class JwtJwkPublisher {

    /**
     * Значение `kty` для RSA-ключей в JWK.
     */
    private static final String JWK_KEY_TYPE_RSA = "RSA";

    /**
     * Значение `use` для signing keys.
     */
    private static final String JWK_USE_SIGNATURE = "sig";

    /**
     * Алгоритм подписи, который публикуем в JWK.
     */
    private static final String JWT_ALGORITHM_RS256 = "RS256";

    /**
     * Стандартное имя поля `kid` в JWK/JWT header.
     */
    private static final String KEY_ID_HEADER = "kid";

    /**
     * Base64url без padding для modulus/exponent в JWK.
     */
    private static final Base64.Encoder BASE64_URL_ENCODER = Base64.getUrlEncoder().withoutPadding();

    /**
     * JWK активного ключа, который соответствует первому элементу ordered key set.
     */
    private final Map<String, Object> activeJwk;

    /**
     * Полный неизменяемый JWKS-снимок для публикации наружу.
     */
    private final List<Map<String, Object>> jwks;

    /**
     * Активный RSA public key в типизированном виде для мест, где нужен не JSON, а java.security key.
     */
    private final RSAPublicKey activeRsaPublicKey;

    /**
     * Собирает JWK/JWKS из заранее упорядоченного списка public keys.
     */
    JwtJwkPublisher(List<JwtNamedPublicKey> orderedPublicKeys) {
        if (orderedPublicKeys == null || orderedPublicKeys.isEmpty()) {
            throw new IllegalArgumentException("JWT public keys must not be empty");
        }

        // Первый ключ считается активным не по отдельному флагу, а по порядку:
        // тот же порядок приходит из JwtKeyMaterialLoader и публикуется наружу в JWKS.
        this.activeRsaPublicKey = requireRsaPublicKey(orderedPublicKeys.get(0).publicKey());

        List<Map<String, Object>> publishedJwks = new ArrayList<>();
        for (JwtNamedPublicKey namedPublicKey : orderedPublicKeys) {
            publishedJwks.add(buildJwk(namedPublicKey.publicKey(), namedPublicKey.keyId()));
        }

        this.activeJwk = publishedJwks.get(0);
        this.jwks = List.copyOf(publishedJwks);
    }

    /**
     * Возвращает JWK активного ключа.
     */
    Map<String, Object> getActiveJwk() {
        return activeJwk;
    }

    /**
     * Возвращает полный JWKS.
     */
    List<Map<String, Object>> getJwks() {
        return jwks;
    }

    /**
     * Возвращает активный RSA public key.
     */
    RSAPublicKey getActiveRsaPublicKey() {
        return activeRsaPublicKey;
    }

    /**
     * Строит один JWK-объект из RSA public key и его `kid`.
     */
    private Map<String, Object> buildJwk(PublicKey resolvedPublicKey, String resolvedKeyId) {
        RSAPublicKey rsaPublicKey = requireRsaPublicKey(resolvedPublicKey);
        return Map.of(
                "kty", JWK_KEY_TYPE_RSA,
                "use", JWK_USE_SIGNATURE,
                "alg", JWT_ALGORITHM_RS256,
                KEY_ID_HEADER, resolvedKeyId,
                "n", toBase64UrlUnsigned(rsaPublicKey.getModulus()),
                "e", toBase64UrlUnsigned(rsaPublicKey.getPublicExponent())
        );
    }

    /**
     * Кодирует положительное BigInteger-значение в unsigned base64url для JWK.
     */
    private static String toBase64UrlUnsigned(BigInteger value) {
        byte[] bytes = value.toByteArray();
        if (bytes.length > 1 && bytes[0] == 0) {
            // BigInteger может добавить ведущий нулевой байт ради знака.
            // Для JWK он не нужен, поэтому убираем его перед base64url-кодированием.
            byte[] trimmed = new byte[bytes.length - 1];
            System.arraycopy(bytes, 1, trimmed, 0, trimmed.length);
            bytes = trimmed;
        }
        return BASE64_URL_ENCODER.encodeToString(bytes);
    }

    /**
     * Проверяет, что ключ действительно RSA, потому что наружу публикуем только RS256-совместимый JWKS.
     */
    private static RSAPublicKey requireRsaPublicKey(PublicKey resolvedPublicKey) {
        if (!(resolvedPublicKey instanceof RSAPublicKey rsaPublicKey)) {
            throw new IllegalStateException("Configured public key is not RSA");
        }
        return rsaPublicKey;
    }
}
