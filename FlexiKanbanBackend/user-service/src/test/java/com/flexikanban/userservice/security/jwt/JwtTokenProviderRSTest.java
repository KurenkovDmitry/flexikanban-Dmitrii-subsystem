package com.flexikanban.userservice.security.jwt;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jws;
import io.jsonwebtoken.JwtException;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.PathResource;
import org.springframework.core.io.Resource;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JwtTokenProviderRSTest {

    @Test
    void createAccessTokenAndParseReturnsExpectedClaims() {
        JwtTokenProviderRS provider = initializedProvider("https://issuer-a", "flexikanban-services", "");
        String token = provider.createAccessToken("user@example.com", Map.of("safe_mode", true, "user_id", "123"));

        Jws<Claims> parsed = provider.parse(token);

        assertEquals("user@example.com", parsed.getBody().getSubject(),
                "input.subject=user@example.com expected.parsedSubject=user@example.com actual.parsedSubject=%s".formatted(parsed.getBody().getSubject()));
        assertEquals("https://issuer-a", parsed.getBody().getIssuer(),
                "input.issuer=https://issuer-a expected.parsedIssuer=https://issuer-a actual.parsedIssuer=%s".formatted(parsed.getBody().getIssuer()));
        assertEquals("flexikanban-services", parsed.getBody().getAudience(),
                "input.audience=flexikanban-services expected.parsedAudience=flexikanban-services actual.parsedAudience=%s".formatted(parsed.getBody().getAudience()));
        assertEquals("123", parsed.getBody().get("user_id", String.class),
                "input.claim.user_id=123 expected.parsedUserId=123 actual.parsedUserId=%s".formatted(parsed.getBody().get("user_id", String.class)));
        assertEquals(true, parsed.getBody().get("safe_mode", Boolean.class),
                "input.claim.safe_mode=true expected.parsedSafeMode=true actual.parsedSafeMode=%s".formatted(parsed.getBody().get("safe_mode", Boolean.class)));
        assertNotNull(parsed.getHeader().get("kid"),
                "input.token expected.header.kid!=null actual.header.kid=null");
    }

    @Test
    void parseRejectsTokenWhenIssuerMismatch() {
        JwtTokenProviderRS issuerA = initializedProvider("https://issuer-a", "aud", "");
        String token = issuerA.createAccessToken("user@example.com", Map.of());

        JwtTokenProviderRS issuerB = initializedProvider("https://issuer-b", "aud", "");

        assertThrows(JwtException.class, () -> issuerB.parse(token),
                "input.tokenIssuer=https://issuer-a parserIssuer=https://issuer-b expected.exception=JwtException actual.exception=null");
    }

    @Test
    void createRefreshTokenContainsProvidedTokenId() {
        JwtTokenProviderRS provider = initializedProvider("https://issuer-a", "aud", "");

        String refresh = provider.createRefreshToken("user@example.com", "refresh-jti-123");
        Claims claims = provider.parse(refresh).getBody();

        assertEquals("user@example.com", claims.getSubject(),
                "input.subject=user@example.com expected.parsedSubject=user@example.com actual.parsedSubject=%s".formatted(claims.getSubject()));
        assertEquals("refresh-jti-123", claims.getId(),
                "input.jti=refresh-jti-123 expected.parsedJti=refresh-jti-123 actual.parsedJti=%s".formatted(claims.getId()));
    }

    @Test
    void createAccessTokenIgnoresReservedAndBrokenCustomClaims() {
        JwtTokenProviderRS provider = initializedProvider("https://issuer-a", "aud", "");

        // Формируем mutable-набор claims, чтобы проверить,
        // что провайдер сам отфильтрует конфликтующие и битые значения.
        Map<String, Object> customClaims = new LinkedHashMap<>();
        customClaims.put("sub", "attacker@example.com");
        customClaims.put("iss", "https://evil.example.com");
        customClaims.put("aud", "foreign-audience");
        customClaims.put("jti", "foreign-jti");
        customClaims.put("nbf", 123L);
        customClaims.put(" ", "blank-claim-name");
        customClaims.put("ignored_null", null);
        customClaims.put("safe_mode", true);

        String token = provider.createAccessToken("user@example.com", customClaims);
        Claims claims = provider.parse(token).getBody();

        assertEquals("user@example.com", claims.getSubject(),
                "input.subject=user@example.com expected.parsedSubject=user@example.com actual.parsedSubject=%s".formatted(claims.getSubject()));
        assertEquals("https://issuer-a", claims.getIssuer(),
                "input.issuer=https://issuer-a expected.parsedIssuer=https://issuer-a actual.parsedIssuer=%s".formatted(claims.getIssuer()));
        assertEquals("aud", claims.getAudience(),
                "input.audience=aud expected.parsedAudience=aud actual.parsedAudience=%s".formatted(claims.getAudience()));
        assertEquals(Boolean.TRUE, claims.get("safe_mode", Boolean.class),
                "expected.claim.safe_mode=true actual.claim.safe_mode=%s".formatted(claims.get("safe_mode", Boolean.class)));
        assertFalse("foreign-jti".equals(claims.getId()),
                "reserved.jti from custom claims must not override generated token id");
        assertFalse(claims.containsKey("ignored_null"),
                "null custom claim must be ignored instead of being serialized into JWT payload");
        assertFalse(claims.containsKey(" "),
                "blank custom claim name must be ignored instead of leaking into JWT payload");
    }

    @Test
    void getJwkReturnsRsaMetadata() {
        JwtTokenProviderRS provider = initializedProvider("https://issuer-a", "aud", "kid-explicit");

        Map<String, Object> jwk = provider.getJwk();

        assertEquals("RSA", jwk.get("kty"), "expected.jwk.kty=RSA actual.jwk.kty=%s".formatted(jwk.get("kty")));
        assertEquals("sig", jwk.get("use"), "expected.jwk.use=sig actual.jwk.use=%s".formatted(jwk.get("use")));
        assertEquals("RS256", jwk.get("alg"), "expected.jwk.alg=RS256 actual.jwk.alg=%s".formatted(jwk.get("alg")));
        assertEquals("kid-explicit", jwk.get("kid"), "expected.jwk.kid=kid-explicit actual.jwk.kid=%s".formatted(jwk.get("kid")));
        assertNotNull(jwk.get("n"), "expected.jwk.n!=null actual.jwk.n=null");
        assertNotNull(jwk.get("e"), "expected.jwk.e!=null actual.jwk.e=null");
        assertFalse(jwk.get("n").toString().isBlank(), "expected.jwk.n non-blank actual.jwk.n blank");
        assertFalse(jwk.get("e").toString().isBlank(), "expected.jwk.e non-blank actual.jwk.e blank");
    }

    @Test
    void getJwksReturnsActiveAndLegacyKeysInStableOrder() {
        GeneratedPemBundle activeBundle = generatePemBundle();
        GeneratedPemBundle legacyBundle = generatePemBundle();

        JwtTokenProviderRS provider = initializedProvider(
                "https://issuer-a",
                "aud",
                "kid-active",
                activeBundle.privateKeyResource(),
                activeBundle.publicKeyResource(),
                legacyBundle.publicKeyLocation(),
                "kid-legacy"
        );

        List<Map<String, Object>> jwks = provider.getJwks();

        assertEquals(2, jwks.size(), "expected.jwks.size=2 actual.jwks.size=%d".formatted(jwks.size()));
        assertEquals("kid-active", jwks.get(0).get("kid"),
                "expected.firstJwkKid=kid-active actual.firstJwkKid=%s".formatted(jwks.get(0).get("kid")));
        assertEquals("kid-legacy", jwks.get(1).get("kid"),
                "expected.secondJwkKid=kid-legacy actual.secondJwkKid=%s".formatted(jwks.get(1).get("kid")));
    }

    @Test
    void configuredKeyIdOverridesCalculatedValue() {
        JwtTokenProviderRS provider = initializedProvider("https://issuer-a", "aud", "manual-kid-01");
        assertEquals("manual-kid-01", provider.getKeyId(),
                "input.configuredKeyId=manual-kid-01 expected.resolvedKeyId=manual-kid-01 actual.resolvedKeyId=%s".formatted(provider.getKeyId()));
    }

    @Test
    void calculatedKeyIdIsGeneratedWhenNotConfigured() {
        JwtTokenProviderRS provider = initializedProvider("https://issuer-a", "aud", "");
        assertNotNull(provider.getKeyId(), "input.configuredKeyId='' expected.resolvedKeyId!=null actual.resolvedKeyId=null");
        assertFalse(provider.getKeyId().isBlank(),
                "input.configuredKeyId='' expected.resolvedKeyId non-blank actual.resolvedKeyId=%s".formatted(provider.getKeyId()));
    }

    @Test
    void createAccessTokenSupportsCustomExpiry() {
        JwtTokenProviderRS provider = initializedProvider("https://issuer-a", "aud", "");
        Instant expiresAt = Instant.now().plusSeconds(900);

        String token = provider.createAccessToken("user@example.com", Map.of("user_id", "123"), expiresAt);
        Claims claims = provider.parse(token).getBody();

        assertTrue(claims.getExpiration().toInstant().isAfter(Instant.now().plusSeconds(600)),
                "expected.expiration to respect custom expiry actual.expiration=%s".formatted(claims.getExpiration().toInstant()));
    }

    @Test
    void parseRejectsBlankToken() {
        JwtTokenProviderRS provider = initializedProvider("https://issuer-a", "aud", "");

        assertThrows(IllegalArgumentException.class, () -> provider.parse("   "),
                "input.token='   ' expected.exception=IllegalArgumentException actual.exception=null");
    }

    @Test
    void parseAcceptsTokenSignedWithLegacyPublicKeyWhenKidConfigured() {
        GeneratedPemBundle activeBundle = generatePemBundle();
        GeneratedPemBundle legacyBundle = generatePemBundle();

        JwtTokenProviderRS legacyProvider = initializedProvider(
                "https://issuer-a",
                "aud",
                "kid-legacy",
                legacyBundle.privateKeyResource(),
                legacyBundle.publicKeyResource(),
                "",
                ""
        );
        String legacyToken = legacyProvider.createAccessToken("legacy-user@example.com", Map.of("user_id", "legacy-1"));

        JwtTokenProviderRS rotatedProvider = initializedProvider(
                "https://issuer-a",
                "aud",
                "kid-active",
                activeBundle.privateKeyResource(),
                activeBundle.publicKeyResource(),
                legacyBundle.publicKeyLocation(),
                "kid-legacy"
        );

        Claims claims = rotatedProvider.parse(legacyToken).getBody();

        assertEquals("legacy-user@example.com", claims.getSubject(),
                "expected.subject=legacy-user@example.com actual.subject=%s".formatted(claims.getSubject()));
        assertEquals("legacy-1", claims.get("user_id", String.class),
                "expected.user_id=legacy-1 actual.user_id=%s".formatted(claims.get("user_id", String.class)));
    }

    private static JwtTokenProviderRS initializedProvider(String issuer, String audience, String keyId) {
        return initializedProvider(
                issuer,
                audience,
                keyId,
                new ClassPathResource("keys/jwt-private.pem"),
                new ClassPathResource("keys/jwt-public.pem"),
                "",
                ""
        );
    }

    private static JwtTokenProviderRS initializedProvider(
            String issuer,
            String audience,
            String keyId,
            Resource privateKeyResource,
            Resource publicKeyResource,
            String additionalPublicKeys,
            String additionalKeyIds
    ) {
        JwtTokenProviderRS provider = new JwtTokenProviderRS();
        ReflectionTestUtils.setField(provider, "accessValidityMs", 60000L);
        ReflectionTestUtils.setField(provider, "refreshValidityMs", 120000L);
        ReflectionTestUtils.setField(provider, "privateKeyPem", privateKeyResource);
        ReflectionTestUtils.setField(provider, "publicKeyPem", publicKeyResource);
        ReflectionTestUtils.setField(provider, "issuer", issuer);
        ReflectionTestUtils.setField(provider, "audience", audience);
        ReflectionTestUtils.setField(provider, "configuredKeyId", keyId);
        ReflectionTestUtils.setField(provider, "additionalPublicKeyLocations", additionalPublicKeys);
        ReflectionTestUtils.setField(provider, "additionalConfiguredKeyIds", additionalKeyIds);
        ReflectionTestUtils.invokeMethod(provider, "init");
        return provider;
    }

    private static GeneratedPemBundle generatePemBundle() {
        try {
            KeyPairGenerator keyPairGenerator = KeyPairGenerator.getInstance("RSA");
            keyPairGenerator.initialize(2048);
            KeyPair keyPair = keyPairGenerator.generateKeyPair();

            String privatePem = pemText("PRIVATE KEY", keyPair.getPrivate().getEncoded());
            String publicPem = pemText("PUBLIC KEY", keyPair.getPublic().getEncoded());

            Path privateKeyPath = Files.createTempFile("jwt-test-private-", ".pem");
            Path publicKeyPath = Files.createTempFile("jwt-test-public-", ".pem");
            Files.writeString(privateKeyPath, privatePem, StandardCharsets.UTF_8);
            Files.writeString(publicKeyPath, publicPem, StandardCharsets.UTF_8);
            privateKeyPath.toFile().deleteOnExit();
            publicKeyPath.toFile().deleteOnExit();

            return new GeneratedPemBundle(
                    new PathResource(privateKeyPath),
                    new PathResource(publicKeyPath),
                    publicKeyPath.toUri().toString()
            );
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to generate RSA test key pair", ex);
        }
    }

    private static String pemText(String pemType, byte[] encodedKey) {
        String base64 = Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.UTF_8))
                .encodeToString(encodedKey);
        return "-----BEGIN " + pemType + "-----\n"
                + base64
                + "\n-----END " + pemType + "-----\n";
    }

    private record GeneratedPemBundle(Resource privateKeyResource, Resource publicKeyResource, String publicKeyLocation) {
    }
}
