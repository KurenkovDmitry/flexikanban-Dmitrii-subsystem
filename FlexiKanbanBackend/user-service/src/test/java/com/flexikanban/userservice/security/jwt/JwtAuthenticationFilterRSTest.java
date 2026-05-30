package com.flexikanban.userservice.security.jwt;

import com.flexikanban.userservice.service.RefreshTokenService;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jws;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.MalformedJwtException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class JwtAuthenticationFilterRSTest {

    private static final AccessTokenClaimsFactory ACCESS_TOKEN_CLAIMS_FACTORY = new AccessTokenClaimsFactory();

    @Mock
    private JwtTokenProviderRS jwtTokenProviderRS;

    @Mock
    private RefreshTokenService refreshTokenService;

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void doFilterRestoresAuthenticationAndAuthoritiesFromJwtClaims() throws Exception {
        JwtAuthenticationFilterRS filter = new JwtAuthenticationFilterRS(
                jwtTokenProviderRS,
                ACCESS_TOKEN_CLAIMS_FACTORY,
                refreshTokenService
        );
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setMethod("GET");
        request.setRequestURI("/api/users/profile");
        request.addHeader("Authorization", "Bearer access-token");

        // Моделируем payload так, как он реально приходит из access token:
        // часть ролей строками, часть через map.authority, плюс мусор, который должен быть отброшен.
        Claims claims = Jwts.claims().setSubject("user@example.com");
        claims.put("roles", List.of("user", Map.of("authority", "ROLE_ADMIN"), 42, " "));

        @SuppressWarnings("unchecked")
        Jws<Claims> jws = mock(Jws.class);
        when(jws.getBody()).thenReturn(claims);
        when(jwtTokenProviderRS.parse("access-token")).thenReturn(jws);

        filter.doFilter(request, new MockHttpServletResponse(), new MockFilterChain());

        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        assertNotNull(authentication, "expected.authentication!=null actual.authentication=null");
        assertEquals("user@example.com", authentication.getName(),
                "expected.authentication.name=user@example.com actual.authentication.name=%s".formatted(authentication.getName()));
        assertEquals(
                Set.of("ROLE_USER", "ROLE_ADMIN"),
                authentication.getAuthorities().stream().map(Object::toString).collect(java.util.stream.Collectors.toSet()),
                "expected.authorities=[ROLE_USER, ROLE_ADMIN] actual.authorities=%s".formatted(authentication.getAuthorities())
        );
    }

    @Test
    void doFilterKeepsRequestAnonymousWhenJwtIsInvalid() throws Exception {
        JwtAuthenticationFilterRS filter = new JwtAuthenticationFilterRS(
                jwtTokenProviderRS,
                ACCESS_TOKEN_CLAIMS_FACTORY,
                refreshTokenService
        );
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setMethod("GET");
        request.setRequestURI("/api/users/profile");
        request.addHeader("Authorization", "Bearer broken-token");
        when(jwtTokenProviderRS.parse("broken-token")).thenThrow(new MalformedJwtException("broken"));

        filter.doFilter(request, new MockHttpServletResponse(), new MockFilterChain());

        assertNull(SecurityContextHolder.getContext().getAuthentication(),
                "invalid JWT must not populate SecurityContext");
    }

    @Test
    void doFilterKeepsRequestAnonymousWhenSubjectBlank() throws Exception {
        JwtAuthenticationFilterRS filter = new JwtAuthenticationFilterRS(
                jwtTokenProviderRS,
                ACCESS_TOKEN_CLAIMS_FACTORY,
                refreshTokenService
        );
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setMethod("GET");
        request.setRequestURI("/api/users/profile");
        request.addHeader("Authorization", "Bearer access-token");

        // Пустой subject считаем битым токеном с точки зрения auth-контекста:
        // downstream-код не должен получить "пользователя без имени".
        Claims claims = Jwts.claims().setSubject("   ");

        @SuppressWarnings("unchecked")
        Jws<Claims> jws = mock(Jws.class);
        when(jws.getBody()).thenReturn(claims);
        when(jwtTokenProviderRS.parse("access-token")).thenReturn(jws);

        filter.doFilter(request, new MockHttpServletResponse(), new MockFilterChain());

        assertNull(SecurityContextHolder.getContext().getAuthentication(),
                "blank JWT subject must not populate SecurityContext");
    }

    @Test
    void doFilterDoesNotInventDefaultRoleWhenRolesClaimMissing() throws Exception {
        JwtAuthenticationFilterRS filter = new JwtAuthenticationFilterRS(
                jwtTokenProviderRS,
                ACCESS_TOKEN_CLAIMS_FACTORY,
                refreshTokenService
        );
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setMethod("GET");
        request.setRequestURI("/api/users/profile");
        request.addHeader("Authorization", "Bearer access-token");

        Claims claims = Jwts.claims().setSubject("user@example.com");

        @SuppressWarnings("unchecked")
        Jws<Claims> jws = mock(Jws.class);
        when(jws.getBody()).thenReturn(claims);
        when(jwtTokenProviderRS.parse("access-token")).thenReturn(jws);

        filter.doFilter(request, new MockHttpServletResponse(), new MockFilterChain());

        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        assertNotNull(authentication, "expected.authentication!=null actual.authentication=null");
        assertEquals(0, authentication.getAuthorities().size(),
                "legacy token without roles must restore zero authorities");
    }

    @Test
    void doFilterKeepsRequestAnonymousWhenBoundSessionAlreadyRevoked() throws Exception {
        JwtAuthenticationFilterRS filter = new JwtAuthenticationFilterRS(
                jwtTokenProviderRS,
                ACCESS_TOKEN_CLAIMS_FACTORY,
                refreshTokenService
        );
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setMethod("GET");
        request.setRequestURI("/api/users/profile");
        request.addHeader("Authorization", "Bearer access-token");

        UUID sessionId = UUID.fromString("00000000-0000-0000-0000-000000000501");
        Claims claims = Jwts.claims().setSubject("user@example.com");
        claims.put(AccessTokenClaimsFactory.SESSION_ID_CLAIM, sessionId.toString());

        @SuppressWarnings("unchecked")
        Jws<Claims> jws = mock(Jws.class);
        when(jws.getBody()).thenReturn(claims);
        when(jwtTokenProviderRS.parse("access-token")).thenReturn(jws);
        when(refreshTokenService.isAccessSessionActive("user@example.com", sessionId)).thenReturn(false);

        filter.doFilter(request, new MockHttpServletResponse(), new MockFilterChain());

        assertNull(SecurityContextHolder.getContext().getAuthentication(),
                "revoked session-bound JWT must not populate SecurityContext");
    }
}
