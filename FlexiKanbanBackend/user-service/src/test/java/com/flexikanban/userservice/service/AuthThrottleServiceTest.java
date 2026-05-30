package com.flexikanban.userservice.service;

import com.flexikanban.userservice.config.AuthThrottleProperties;
import com.flexikanban.userservice.dto.LoginRequest;
import com.flexikanban.userservice.model.AuthThrottleEntry;
import com.flexikanban.userservice.model.AuthThrottleScope;
import com.flexikanban.userservice.repository.AuthThrottleEntryRepository;
import com.flexikanban.userservice.security.AuthThrottledException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthThrottleServiceTest {

    @Mock
    private AuthThrottleEntryRepository authThrottleEntryRepository;

    private final Map<String, AuthThrottleEntry> storage = new HashMap<>();
    private final MutableClock clock = new MutableClock(Instant.parse("2026-03-18T12:00:00Z"), ZoneOffset.UTC);

    private AuthThrottleService authThrottleService;

    @BeforeEach
    void setUp() {
        authThrottleService = new AuthThrottleService(authThrottleEntryRepository, new AuthThrottleProperties(), clock);

        lenient().when(authThrottleEntryRepository.findForUpdate(any(AuthThrottleScope.class), anyString(), anyString()))
                .thenAnswer(invocation -> Optional.ofNullable(storage.get(key(
                        invocation.getArgument(0, AuthThrottleScope.class),
                        invocation.getArgument(1, String.class),
                        invocation.getArgument(2, String.class)
                ))));

        lenient().when(authThrottleEntryRepository.save(any(AuthThrottleEntry.class)))
                .thenAnswer(invocation -> {
                    AuthThrottleEntry entry = invocation.getArgument(0, AuthThrottleEntry.class);
                    if (entry.getId() == null) {
                        entry.setId(UUID.randomUUID());
                    }
                    storage.put(key(entry.getScope(), entry.getSourceKey(), entry.getSubjectKey()), entry);
                    return entry;
                });

        lenient().doAnswer(invocation -> {
            storage.remove(key(
                    invocation.getArgument(0, AuthThrottleScope.class),
                    invocation.getArgument(1, String.class),
                    invocation.getArgument(2, String.class)
            ));
            return null;
        }).when(authThrottleEntryRepository).deleteByScopeAndSourceKeyAndSubjectKey(any(AuthThrottleScope.class), anyString(), anyString());
    }

    @Test
    void loginPasswordThrottleBlocksAfterFourthFailure() {
        AuthThrottleService.LoginAttemptContext context = buildAttempt("198.51.100.10", "user@example.com", "Password1");

        authThrottleService.recordFailedLogin(context);
        authThrottleService.recordFailedLogin(context);
        authThrottleService.recordFailedLogin(context);
        authThrottleService.recordFailedLogin(context);

        AuthThrottledException ex = assertThrows(AuthThrottledException.class, () -> authThrottleService.assertLoginAllowed(context));

        assertEquals(30L, ex.getRetryAfterSeconds(),
                "input.failures=4 expected.retryAfterSeconds=30 actual.retryAfterSeconds=%d".formatted(ex.getRetryAfterSeconds()));
    }

    @Test
    void passwordSprayThrottleBlocksSamePasswordAcrossDifferentLogins() {
        for (int i = 0; i < 6; i++) {
            authThrottleService.recordFailedLogin(buildAttempt("198.51.100.20", "user" + i + "@example.com", "CommonPassword1"));
        }

        AuthThrottledException ex = assertThrows(
                AuthThrottledException.class,
                () -> authThrottleService.assertLoginAllowed(buildAttempt("198.51.100.20", "other@example.com", "CommonPassword1"))
        );

        assertEquals(60L, ex.getRetryAfterSeconds(),
                "input.samePasswordFailures=6 expected.retryAfterSeconds=60 actual.retryAfterSeconds=%d".formatted(ex.getRetryAfterSeconds()));
    }

    @Test
    void loginPasswordThrottleCapsRetryAfterAtOneDay() {
        AuthThrottleService.LoginAttemptContext context = buildAttempt("198.51.100.40", "user@example.com", "Password1");

        for (int i = 0; i < 28; i++) {
            authThrottleService.recordFailedLogin(context);
        }

        AuthThrottledException ex = assertThrows(AuthThrottledException.class, () -> authThrottleService.assertLoginAllowed(context));

        assertEquals(86_400L, ex.getRetryAfterSeconds(),
                "input.failures=28 expected.retryAfterSeconds=86400 actual.retryAfterSeconds=%d".formatted(ex.getRetryAfterSeconds()));
    }

    @Test
    void loginPasswordThrottleStaysActiveUntilOneDayPasses() {
        AuthThrottleService.LoginAttemptContext context = buildAttempt("198.51.100.50", "user@example.com", "Password1");

        for (int i = 0; i < 28; i++) {
            authThrottleService.recordFailedLogin(context);
        }

        clock.advance(Duration.ofHours(23));

        AuthThrottledException ex = assertThrows(AuthThrottledException.class, () -> authThrottleService.assertLoginAllowed(context));

        assertEquals(3_600L, ex.getRetryAfterSeconds(),
                "input.failures=28,input.elapsedHours=23 expected.retryAfterSeconds=3600 actual.retryAfterSeconds=%d".formatted(ex.getRetryAfterSeconds()));

        clock.advance(Duration.ofHours(1));

        assertDoesNotThrow(() -> authThrottleService.assertLoginAllowed(context),
                "input.failures=28,input.elapsedHours=24 expected.loginAllowed=true actual.loginAllowed=false");
    }

    @Test
    void transactionalMethodsUseJpaTransactionManager() throws Exception {
        assertTransactionalManager(
                AuthThrottleService.class.getMethod("assertLoginAllowed", AuthThrottleService.LoginAttemptContext.class)
        );
        assertTransactionalManager(
                AuthThrottleService.class.getMethod("recordFailedLogin", AuthThrottleService.LoginAttemptContext.class)
        );
        assertTransactionalManager(
                AuthThrottleService.class.getMethod("recordSuccessfulLogin", AuthThrottleService.LoginAttemptContext.class)
        );
        assertTransactionalManager(
                AuthThrottleService.class.getMethod("cleanupExpiredEntries")
        );
    }

    @Test
    void successfulLoginClearsOnlySourceAndLoginBucket() {
        AuthThrottleService.LoginAttemptContext context = buildAttempt("198.51.100.30", "user@example.com", "Password1");

        authThrottleService.recordFailedLogin(context);
        authThrottleService.recordFailedLogin(context);
        authThrottleService.recordFailedLogin(context);
        authThrottleService.recordFailedLogin(context);

        authThrottleService.recordSuccessfulLogin(context);

        assertDoesNotThrow(() -> authThrottleService.assertLoginAllowed(context),
                "input.successAfterFailures expected.loginAllowed=true actual.loginAllowed=false");
        verify(authThrottleEntryRepository).deleteByScopeAndSourceKeyAndSubjectKey(AuthThrottleScope.LOGIN_EMAIL, context.sourceKey(), context.emailKey());
    }

    @Test
    void cleanupDeletesExpiredEntries() {
        authThrottleService.cleanupExpiredEntries();

        verify(authThrottleEntryRepository).deleteByExpiresAtBefore(clock.instant());
    }

    private AuthThrottleService.LoginAttemptContext buildAttempt(String remoteAddr, String email, String password) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr(remoteAddr);

        LoginRequest loginRequest = new LoginRequest();
        loginRequest.setEmail(email);
        loginRequest.setPassword(password);
        return authThrottleService.buildLoginAttempt(request, loginRequest);
    }

    private String key(AuthThrottleScope scope, String sourceKey, String subjectKey) {
        return scope + "|" + sourceKey + "|" + subjectKey;
    }

    private void assertTransactionalManager(Method method) {
        Transactional transactional = method.getAnnotation(Transactional.class);
        assertNotNull(transactional,
                "input.method=%s expected.transactionalAnnotation=true actual.transactionalAnnotation=false".formatted(method.getName()));
        assertEquals("transactionManager", transactional.transactionManager(),
                "input.method=%s expected.transactionManager=transactionManager actual.transactionManager=%s"
                        .formatted(method.getName(), transactional.transactionManager()));
    }

    private static final class MutableClock extends Clock {
        private Instant currentInstant;
        private final ZoneId zone;

        private MutableClock(Instant currentInstant, ZoneId zone) {
            this.currentInstant = currentInstant;
            this.zone = zone;
        }

        @Override
        public ZoneId getZone() {
            return zone;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return new MutableClock(currentInstant, zone);
        }

        @Override
        public Instant instant() {
            return currentInstant;
        }

        private void advance(Duration duration) {
            currentInstant = currentInstant.plus(duration);
        }
    }
}
