package com.flexikanban.userservice.controller;

import com.flexikanban.userservice.security.jwt.JwtTokenProviderRS;
import com.flexikanban.userservice.service.TrustedClientService;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jws;
import io.jsonwebtoken.Jwts;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.ResponseEntity;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TokenIntrospectionControllerTest {

    @Mock
    private TrustedClientService trustedClientService;
    @Mock
    private JwtTokenProviderRS jwtTokenProviderRS;

    @Test
    void introspectReturnsActivePayloadForValidBasicClient() {
        TokenIntrospectionController controller = new TokenIntrospectionController(trustedClientService, jwtTokenProviderRS);
        String auth = basic("svc_demo", "sso_secret");
        String userId = UUID.randomUUID().toString();

        Claims claims = Jwts.claims()
                .setSubject("user@example.com")
                .setIssuer("https://auth.example.com")
                .setAudience("flexikanban-services")
                .setId("token-id-1")
                .setIssuedAt(new Date(1_700_000_000_000L))
                .setExpiration(new Date(1_700_000_900_000L));
        claims.put("user_id", userId);
        claims.put("safe_mode", true);
        claims.put("roles", List.of(Map.of("authority", "ROLE_USER")));

        @SuppressWarnings("unchecked")
        Jws<Claims> jws = mock(Jws.class);
        when(jws.getBody()).thenReturn(claims);
        when(trustedClientService.authenticateForIntrospection("svc_demo", "sso_secret")).thenReturn(true);
        when(jwtTokenProviderRS.parse("access-token")).thenReturn(jws);

        ResponseEntity<?> response = controller.introspect(auth, "access-token", null, null);

        assertEquals(200, response.getStatusCode().value(), "expected.status=200 actual.status=%d".formatted(response.getStatusCode().value()));
        @SuppressWarnings("unchecked")
        Map<String, Object> body = (Map<String, Object>) response.getBody();
        assertNotNull(body, "expected.body!=null actual.body=null");
        assertEquals(Boolean.TRUE, body.get("active"),
                "expected.active=true actual.active=%s".formatted(body.get("active")));
        assertEquals(userId, body.get("user_id"),
                "expected.user_id=%s actual.user_id=%s".formatted(userId, body.get("user_id")));
        assertEquals(List.of("ROLE_USER"), body.get("roles"),
                "expected.roles=[ROLE_USER] actual.roles=%s".formatted(body.get("roles")));
    }

    @Test
    void introspectRejectsUnknownClient() {
        TokenIntrospectionController controller = new TokenIntrospectionController(trustedClientService, jwtTokenProviderRS);
        when(trustedClientService.authenticateForIntrospection("svc_demo", "bad")).thenReturn(false);

        ResponseEntity<?> response = controller.introspect(null, "access-token", "svc_demo", "bad");

        assertEquals(401, response.getStatusCode().value(), "expected.status=401 actual.status=%d".formatted(response.getStatusCode().value()));
        assertTrue(response.getHeaders().containsKey("WWW-Authenticate"),
                "expected.WWW-Authenticate header to be present");
    }

    @Test
    void introspectReturnsInactiveForInvalidToken() {
        TokenIntrospectionController controller = new TokenIntrospectionController(trustedClientService, jwtTokenProviderRS);
        when(trustedClientService.authenticateForIntrospection("svc_demo", "sso_secret")).thenReturn(true);
        when(jwtTokenProviderRS.parse("bad-token")).thenThrow(new io.jsonwebtoken.MalformedJwtException("bad"));

        ResponseEntity<?> response = controller.introspect(null, "bad-token", "svc_demo", "sso_secret");

        assertEquals(200, response.getStatusCode().value(), "expected.status=200 actual.status=%d".formatted(response.getStatusCode().value()));
        @SuppressWarnings("unchecked")
        Map<String, Object> body = (Map<String, Object>) response.getBody();
        assertEquals(Boolean.FALSE, body.get("active"),
                "expected.active=false actual.active=%s".formatted(body.get("active")));
    }

    private static String basic(String clientId, String secret) {
        String value = clientId + ":" + secret;
        return "Basic " + Base64.getEncoder().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }
}
