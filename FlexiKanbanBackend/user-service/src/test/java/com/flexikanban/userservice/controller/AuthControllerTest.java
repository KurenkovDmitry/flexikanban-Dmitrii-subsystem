package com.flexikanban.userservice.controller;

import com.flexikanban.userservice.dto.LoginRequest;
import com.flexikanban.userservice.model.AppUser;
import com.flexikanban.userservice.model.RefreshToken;
import com.flexikanban.userservice.model.Who;
import com.flexikanban.userservice.repository.WhoRepository;
import com.flexikanban.userservice.security.AuthThrottledException;
import com.flexikanban.userservice.security.EmailNotConfirmedException;
import com.flexikanban.userservice.security.RefreshTokenValidationException;
import com.flexikanban.userservice.security.jwt.AccessTokenClaimsFactory;
import com.flexikanban.userservice.security.jwt.JwtTokenProviderRS;
import com.flexikanban.userservice.service.AuthThrottleService;
import com.flexikanban.userservice.service.RefreshTokenService;
import com.flexikanban.userservice.service.TechnicalEmailNotificationService;
import com.flexikanban.userservice.web.CookieUtil;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthControllerTest {

    private static final AccessTokenClaimsFactory ACCESS_TOKEN_CLAIMS_FACTORY = new AccessTokenClaimsFactory();

    @Mock
    private JwtTokenProviderRS jwtTokenProviderRS;
    @Mock
    private RefreshTokenService refreshTokenService;
    @Mock
    private CookieUtil cookieUtil;
    @Mock
    private AuthenticationManager authenticationManager;
    @Mock
    private WhoRepository whoRepository;
    @Mock
    private AuthThrottleService authThrottleService;
    @Mock
    private TechnicalEmailNotificationService technicalEmailNotificationService;

    @Test
    void loginReturnsAccessTokenAndSetsRefreshCookie() {
        AuthController controller = controller();
        LoginRequest request = new LoginRequest();
        request.setEmail("user@example.com");
        request.setPassword("password");
        MockHttpServletRequest httpRequest = new MockHttpServletRequest();
        httpRequest.addHeader(HttpHeaders.USER_AGENT, "Firefox Test");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AuthThrottleService.LoginAttemptContext attemptContext =
                new AuthThrottleService.LoginAttemptContext("source", "email", "password");
        UUID sessionId = UUID.fromString("00000000-0000-0000-0000-000000000611");

        UserDetails principal = User.withUsername("user@example.com").password("x").authorities("ROLE_USER").build();
        Authentication authentication = new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities());
        Who who = buildWho("user@example.com", true);
        when(authThrottleService.buildLoginAttempt(httpRequest, request)).thenReturn(attemptContext);
        when(authenticationManager.authenticate(any(UsernamePasswordAuthenticationToken.class))).thenReturn(authentication);
        when(whoRepository.findByEmail("user@example.com")).thenReturn(Optional.of(who));
        when(jwtTokenProviderRS.createAccessToken(
                eq("user@example.com"),
                eq(ACCESS_TOKEN_CLAIMS_FACTORY.buildClaims(who.getId(), true, List.of("ROLE_USER"), sessionId))
        )).thenReturn("access-token");
        when(refreshTokenService.createRefreshToken("user@example.com", "Firefox Test"))
                .thenReturn(RefreshToken.builder().id(sessionId).token("refresh-token").email("user@example.com").build());

        ResponseEntity<?> entity = controller.login(request, httpRequest, response);

        assertEquals(200, entity.getStatusCode().value(), "input.email=user@example.com expected.status=200 actual.status=%d".formatted(entity.getStatusCode().value()));
        @SuppressWarnings("unchecked")
        Map<String, Object> body = (Map<String, Object>) entity.getBody();
        assertNotNull(body, "input.login expected.body!=null actual.body=null");
        assertEquals("access-token", body.get("accessToken"),
                "input.email=user@example.com expected.accessToken=access-token actual.accessToken=%s".formatted(body.get("accessToken")));
        verify(authThrottleService).assertLoginAllowed(attemptContext);
        verify(authThrottleService).recordSuccessfulLogin(attemptContext);
        verify(cookieUtil).addRefreshTokenCookie(httpRequest, response, "refresh-token");
        verify(technicalEmailNotificationService).notifySuccessfulLoginIfEnabled(who.getAppUser(), "Firefox Test");
    }

    @Test
    void loginReturnsUnauthorizedWhenWhoMissing() {
        AuthController controller = controller();
        LoginRequest request = new LoginRequest();
        request.setEmail("missing@example.com");
        request.setPassword("password");
        MockHttpServletRequest httpRequest = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        AuthThrottleService.LoginAttemptContext attemptContext =
                new AuthThrottleService.LoginAttemptContext("source", "email", "password");

        UserDetails principal = User.withUsername("missing@example.com").password("x").authorities("ROLE_USER").build();
        Authentication authentication = new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities());
        when(authThrottleService.buildLoginAttempt(httpRequest, request)).thenReturn(attemptContext);
        when(authenticationManager.authenticate(any(UsernamePasswordAuthenticationToken.class))).thenReturn(authentication);
        when(whoRepository.findByEmail("missing@example.com")).thenReturn(Optional.empty());

        ResponseEntity<?> entity = controller.login(request, httpRequest, response);

        assertEquals(401, entity.getStatusCode().value(), "input.email=missing@example.com expected.status=401 actual.status=%d".formatted(entity.getStatusCode().value()));
        @SuppressWarnings("unchecked")
        Map<String, Object> body = (Map<String, Object>) entity.getBody();
        assertEquals("Пользователь не найден", body.get("error"),
                "input.email=missing@example.com expected.error='Пользователь не найден' actual.error=%s".formatted(body.get("error")));
    }

    @Test
    void refreshReturnsNewAccessTokenAndRotatesCookie() {
        AuthController controller = controller();
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(HttpHeaders.USER_AGENT, "Chrome Test");
        MockHttpServletResponse response = new MockHttpServletResponse();
        UUID sessionId = UUID.fromString("00000000-0000-0000-0000-000000000612");

        RefreshToken verified = RefreshToken.builder().id(sessionId).token("old").email("user@example.com").build();
        RefreshToken rotated = RefreshToken.builder().id(sessionId).token("new").email("user@example.com").build();
        Who who = buildWho("user@example.com", false);
        when(cookieUtil.getRefreshTokenFromCookie(request)).thenReturn("old");
        when(refreshTokenService.verifyRefreshToken("old")).thenReturn(verified);
        when(whoRepository.findByEmail("user@example.com")).thenReturn(Optional.of(who));
        when(jwtTokenProviderRS.createAccessToken(
                eq("user@example.com"),
                eq(ACCESS_TOKEN_CLAIMS_FACTORY.buildClaims(who.getId(), false, List.of(), sessionId))
        )).thenReturn("new-access");
        when(refreshTokenService.rotateRefreshToken(verified, "Chrome Test")).thenReturn(rotated);

        ResponseEntity<?> entity = controller.refresh(request, response);

        assertEquals(200, entity.getStatusCode().value(), "input.refreshToken=old expected.status=200 actual.status=%d".formatted(entity.getStatusCode().value()));
        @SuppressWarnings("unchecked")
        Map<String, Object> body = (Map<String, Object>) entity.getBody();
        assertEquals("new-access", body.get("accessToken"),
                "input.refreshToken=old expected.accessToken=new-access actual.accessToken=%s".formatted(body.get("accessToken")));
        verify(cookieUtil).addRefreshTokenCookie(request, response, "new");
    }

    @Test
    void refreshThrowsValidationExceptionWhenWhoMissing() {
        AuthController controller = controller();
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        RefreshToken verified = RefreshToken.builder().token("old").email("missing@example.com").build();
        when(cookieUtil.getRefreshTokenFromCookie(request)).thenReturn("old");
        when(refreshTokenService.verifyRefreshToken("old")).thenReturn(verified);
        when(whoRepository.findByEmail("missing@example.com")).thenReturn(Optional.empty());

        RefreshTokenValidationException ex = assertThrows(
                RefreshTokenValidationException.class,
                () -> controller.refresh(request, response),
                "missing refresh token owner must surface as RefreshTokenValidationException"
        );

        assertEquals("REFRESH_TOKEN_OWNER_NOT_FOUND", ex.getReasonCode(),
                "expected.reasonCode=REFRESH_TOKEN_OWNER_NOT_FOUND actual.reasonCode=%s".formatted(ex.getReasonCode()));
    }

    @Test
    void refreshNormalizesOwnerEmailBeforeLookup() {
        AuthController controller = controller();
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(HttpHeaders.USER_AGENT, "Chrome Test");
        MockHttpServletResponse response = new MockHttpServletResponse();
        UUID sessionId = UUID.fromString("00000000-0000-0000-0000-000000000613");

        RefreshToken verified = RefreshToken.builder().id(sessionId).token("old").email(" User@Example.com ").build();
        RefreshToken rotated = RefreshToken.builder().id(sessionId).token("new").email("user@example.com").build();
        Who who = buildWho("user@example.com", false);
        when(cookieUtil.getRefreshTokenFromCookie(request)).thenReturn("old");
        when(refreshTokenService.verifyRefreshToken("old")).thenReturn(verified);
        when(whoRepository.findByEmail("user@example.com")).thenReturn(Optional.of(who));
        when(jwtTokenProviderRS.createAccessToken(
                eq("user@example.com"),
                eq(ACCESS_TOKEN_CLAIMS_FACTORY.buildClaims(who.getId(), false, List.of(), sessionId))
        )).thenReturn("new-access");
        when(refreshTokenService.rotateRefreshToken(verified, "Chrome Test")).thenReturn(rotated);

        ResponseEntity<?> entity = controller.refresh(request, response);

        assertEquals(200, entity.getStatusCode().value(), "input.refreshToken=old expected.status=200 actual.status=%d".formatted(entity.getStatusCode().value()));
        verify(cookieUtil).addRefreshTokenCookie(request, response, "new");
    }

    @Test
    void logoutInvalidatesTokenAndClearsCookie() {
        AuthController controller = controller();
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        when(cookieUtil.getRefreshTokenFromCookie(request)).thenReturn("token-to-invalidate");

        ResponseEntity<?> entity = controller.logout(request, response);

        assertEquals(204, entity.getStatusCode().value(), "input.token=token-to-invalidate expected.status=204 actual.status=%d".formatted(entity.getStatusCode().value()));
        verify(refreshTokenService).invalidate("token-to-invalidate");
        verify(cookieUtil).clearRefreshTokenCookie(request, response);
    }

    @Test
    void handleBadCredentialsReturnsExpectedBody() {
        AuthController controller = controller();

        ResponseEntity<?> entity = controller.handleBadCredentials(new BadCredentialsException("bad"));

        assertEquals(401, entity.getStatusCode().value(), "input.exception=BadCredentials expected.status=401 actual.status=%d".formatted(entity.getStatusCode().value()));
        @SuppressWarnings("unchecked")
        Map<String, Object> body = (Map<String, Object>) entity.getBody();
        assertEquals("Неверный email или пароль", body.get("error"),
                "input.exception=BadCredentials expected.error='Неверный email или пароль' actual.error=%s".formatted(body.get("error")));
    }

    @Test
    void handleEmailNotConfirmedReturnsExpectedBody() {
        AuthController controller = controller();

        ResponseEntity<?> entity = controller.handleEmailNotConfirmed(new EmailNotConfirmedException("not confirmed"));

        assertEquals(403, entity.getStatusCode().value(), "input.exception=EmailNotConfirmed expected.status=403 actual.status=%d".formatted(entity.getStatusCode().value()));
        @SuppressWarnings("unchecked")
        Map<String, Object> body = (Map<String, Object>) entity.getBody();
        assertEquals("EMAIL_NOT_CONFIRMED", body.get("code"),
                "input.exception=EmailNotConfirmed expected.code=EMAIL_NOT_CONFIRMED actual.code=%s".formatted(body.get("code")));
    }

    @Test
    void handleEmailNotConfirmedPropagatesCustomReasonCode() {
        AuthController controller = controller();

        ResponseEntity<?> entity = controller.handleEmailNotConfirmed(
                new EmailNotConfirmedException("EMAIL_CONFIRMATION_REQUIRED", "not confirmed")
        );

        assertEquals(403, entity.getStatusCode().value(), "input.exception=EmailNotConfirmed expected.status=403 actual.status=%d".formatted(entity.getStatusCode().value()));
        @SuppressWarnings("unchecked")
        Map<String, Object> body = (Map<String, Object>) entity.getBody();
        assertEquals("EMAIL_CONFIRMATION_REQUIRED", body.get("code"),
                "input.exception=EmailNotConfirmed expected.code=EMAIL_CONFIRMATION_REQUIRED actual.code=%s".formatted(body.get("code")));
    }

    @Test
    void loginRecordsFailureWhenAuthenticationFails() {
        AuthController controller = controller();
        LoginRequest request = new LoginRequest();
        request.setEmail("user@example.com");
        request.setPassword("bad-password");
        MockHttpServletRequest httpRequest = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        AuthThrottleService.LoginAttemptContext attemptContext =
                new AuthThrottleService.LoginAttemptContext("source", "email", "password");

        when(authThrottleService.buildLoginAttempt(httpRequest, request)).thenReturn(attemptContext);
        when(authenticationManager.authenticate(any(UsernamePasswordAuthenticationToken.class)))
                .thenThrow(new BadCredentialsException("bad"));

        try {
            controller.login(request, httpRequest, response);
        } catch (BadCredentialsException ignored) {
            // expected
        }

        verify(authThrottleService).recordFailedLogin(attemptContext);
    }

    @Test
    void handleAuthThrottledReturnsExpectedBody() {
        AuthController controller = controller();

        ResponseEntity<?> entity = controller.handleAuthThrottled(
                new AuthThrottledException("Слишком много попыток входа. Повторите позже", "AUTH_RATE_LIMITED", 42)
        );

        assertEquals(429, entity.getStatusCode().value(), "input.exception=AuthThrottled expected.status=429 actual.status=%d".formatted(entity.getStatusCode().value()));
        assertEquals("42", entity.getHeaders().getFirst("Retry-After"),
                "input.retryAfter=42 expected.headerRetryAfter=42 actual.headerRetryAfter=%s".formatted(entity.getHeaders().getFirst("Retry-After")));
        @SuppressWarnings("unchecked")
        Map<String, Object> body = (Map<String, Object>) entity.getBody();
        assertEquals(42L, body.get("retry_after_seconds"),
                "input.retryAfter=42 expected.bodyRetryAfter=42 actual.bodyRetryAfter=%s".formatted(body.get("retry_after_seconds")));
    }

    @Test
    void handleRefreshTokenValidationReturnsUnauthorizedAndClearsCookie() {
        AuthController controller = controller();
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        ResponseEntity<?> entity = controller.handleRefreshTokenValidation(
                new RefreshTokenValidationException("INVALID_REFRESH_TOKEN", "Refresh token invalid"),
                request,
                response
        );

        assertEquals(401, entity.getStatusCode().value(), "input.exception=RefreshTokenValidation expected.status=401 actual.status=%d".formatted(entity.getStatusCode().value()));
        verify(cookieUtil).clearRefreshTokenCookie(request, response);
        @SuppressWarnings("unchecked")
        Map<String, Object> body = (Map<String, Object>) entity.getBody();
        assertEquals("INVALID_REFRESH_TOKEN", body.get("code"),
                "input.exception=RefreshTokenValidation expected.code=INVALID_REFRESH_TOKEN actual.code=%s".formatted(body.get("code")));
    }

    private AuthController controller() {
        return new AuthController(
                ACCESS_TOKEN_CLAIMS_FACTORY,
                jwtTokenProviderRS,
                refreshTokenService,
                cookieUtil,
                authenticationManager,
                whoRepository,
                authThrottleService,
                technicalEmailNotificationService
        );
    }

    private static Who buildWho(String email, boolean safeMode) {
        UUID userId = UUID.randomUUID();
        AppUser appUser = new AppUser();
        appUser.setId(userId);
        appUser.setSafeMode(safeMode);
        appUser.setTechnicalNewsletterSubscribed(true);

        Who who = new Who();
        who.setId(userId);
        who.setEmail(email);
        who.setAppUser(appUser);
        return who;
    }
}
