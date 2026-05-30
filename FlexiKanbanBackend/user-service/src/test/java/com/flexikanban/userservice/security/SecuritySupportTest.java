package com.flexikanban.userservice.security;

import org.junit.jupiter.api.Test;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SecuritySupportTest {

    @Test
    void opaqueTokenHashRejectsBlankInput() {
        assertThrows(IllegalArgumentException.class, () -> OpaqueTokenSupport.sha256Hex("   "),
                "input.rawToken='   ' expected.exception=IllegalArgumentException actual.exception=null");
    }

    @Test
    void userSecurityPrincipalEraseCredentialsClearsPasswordAndSalt() {
        UserSecurityPrincipal principal = new UserSecurityPrincipal(
                "user@example.com",
                "{bcrypt}hash",
                "per-user-salt",
                UUID.randomUUID(),
                false,
                List.of(new SimpleGrantedAuthority("ROLE_USER"))
        );

        principal.eraseCredentials();

        assertNull(principal.getPassword(),
                "expected.password=null after eraseCredentials actual.password=%s".formatted(principal.getPassword()));
        assertEquals("", principal.getSalt(),
                "expected.salt='' after eraseCredentials actual.salt=%s".formatted(principal.getSalt()));
    }

    @Test
    void authThrottledExceptionRejectsNegativeRetryAfter() {
        assertThrows(IllegalArgumentException.class,
                () -> new AuthThrottledException("Слишком много попыток", "AUTH_RATE_LIMITED", -1),
                "negative retryAfterSeconds must be rejected");
    }

    @Test
    void refreshTokenValidationExceptionRejectsBlankReasonCode() {
        assertThrows(IllegalArgumentException.class,
                () -> new RefreshTokenValidationException("   ", "Refresh token invalid"),
                "blank reasonCode must be rejected");
    }
}
