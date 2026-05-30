package com.flexikanban.userservice.controller;

import com.flexikanban.userservice.security.jwt.JwtTokenProviderRS;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class OidcDiscoveryControllerTest {

    @Test
    void jwksReturnsAllPublishedKeysFromProvider() {
        JwtTokenProviderRS jwtTokenProviderRS = mock(JwtTokenProviderRS.class);
        when(jwtTokenProviderRS.getJwks()).thenReturn(List.of(
                Map.of("kid", "active-kid", "kty", "RSA"),
                Map.of("kid", "legacy-kid", "kty", "RSA")
        ));

        OidcDiscoveryController controller = new OidcDiscoveryController(jwtTokenProviderRS);

        Map<String, Object> response = controller.jwks();

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> keys = (List<Map<String, Object>>) response.get("keys");
        assertNotNull(keys, "expected.keys!=null actual.keys=null");
        assertEquals(2, keys.size(), "expected.keys.size=2 actual.keys.size=%d".formatted(keys.size()));
        assertEquals("active-kid", keys.get(0).get("kid"),
                "expected.firstKeyKid=active-kid actual.firstKeyKid=%s".formatted(keys.get(0).get("kid")));
        assertEquals("legacy-kid", keys.get(1).get("kid"),
                "expected.secondKeyKid=legacy-kid actual.secondKeyKid=%s".formatted(keys.get(1).get("kid")));
    }
}
