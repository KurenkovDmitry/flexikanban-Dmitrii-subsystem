package com.flexikanban.userservice.service;

import com.flexikanban.userservice.dto.UserSessionsResponse;
import com.flexikanban.userservice.model.AppUser;
import com.flexikanban.userservice.model.RefreshToken;
import com.flexikanban.userservice.repository.RefreshTokenRepository;
import com.flexikanban.userservice.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RefreshTokenServiceTest {

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private Clock clock;

    private RefreshTokenService refreshTokenService;

    @BeforeEach
    void setUp() {
        refreshTokenService = new RefreshTokenService(refreshTokenRepository, userRepository, clock);
    }

    @Test
    void createRefreshTokenAllowsParallelSessionsForSameEmail() {
        Instant fixedNow = Instant.parse("2026-03-28T10:00:00Z");
        UUID ownerUserId = UUID.fromString("00000000-0000-0000-0000-000000000101");
        when(clock.instant()).thenReturn(fixedNow, fixedNow.plusSeconds(1));
        when(refreshTokenRepository.save(any(RefreshToken.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(userRepository.findByWho_Email("user@example.com")).thenReturn(Optional.of(buildUser(ownerUserId, "user@example.com")));
        when(refreshTokenRepository.findAllByAppUserIdAndExpiryDateAfterOrderByLastUsedAtAscCreatedAtAsc(ownerUserId, fixedNow))
                .thenReturn(List.of());
        when(refreshTokenRepository.findAllByAppUserIdAndExpiryDateAfterOrderByLastUsedAtAscCreatedAtAsc(ownerUserId, fixedNow.plusSeconds(1)))
                .thenReturn(List.of());

        RefreshToken firstCreated = refreshTokenService.createRefreshToken("user@example.com");
        RefreshToken secondCreated = refreshTokenService.createRefreshToken("user@example.com");

        assertNotNull(firstCreated.getToken(), "input.email=user@example.com expected.firstToken!=null actual.firstToken=null");
        assertNotNull(secondCreated.getToken(), "input.email=user@example.com expected.secondToken!=null actual.secondToken=null");
        assertEquals(ownerUserId, firstCreated.getAppUserId(),
                "input.email=user@example.com expected.firstUserId=%s actual.firstUserId=%s".formatted(ownerUserId, firstCreated.getAppUserId()));
        assertEquals(ownerUserId, secondCreated.getAppUserId(),
                "input.email=user@example.com expected.secondUserId=%s actual.secondUserId=%s".formatted(ownerUserId, secondCreated.getAppUserId()));
        assertEquals("user@example.com", firstCreated.getEmail(), "input.email=user@example.com expected.firstEmail=user@example.com actual.firstEmail=%s".formatted(firstCreated.getEmail()));
        assertEquals("user@example.com", secondCreated.getEmail(), "input.email=user@example.com expected.secondEmail=user@example.com actual.secondEmail=%s".formatted(secondCreated.getEmail()));
        assertTrue(!firstCreated.getToken().equals(secondCreated.getToken()),
                "expected.distinctSessionTokens=true actual.firstToken=%s actual.secondToken=%s"
                        .formatted(firstCreated.getToken(), secondCreated.getToken()));
        Duration actualDuration = Duration.between(fixedNow, firstCreated.getExpiryDate());
        assertEquals(Duration.ofDays(14), actualDuration,
                "input.email=user@example.com expected.expiryDuration=PT336H actual.expiryDuration=%s".formatted(actualDuration));

        verify(refreshTokenRepository, never()).delete(any(RefreshToken.class));
        verify(refreshTokenRepository, times(2)).save(any(RefreshToken.class));
    }

    @Test
    void createRefreshTokenWithoutExistingSavesNew() {
        Instant fixedNow = Instant.parse("2026-03-28T11:00:00Z");
        UUID ownerUserId = UUID.fromString("00000000-0000-0000-0000-000000000102");
        when(clock.instant()).thenReturn(fixedNow);
        when(refreshTokenRepository.save(any(RefreshToken.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(userRepository.findByWho_Email("new@example.com")).thenReturn(Optional.of(buildUser(ownerUserId, "new@example.com")));
        when(refreshTokenRepository.findAllByAppUserIdAndExpiryDateAfterOrderByLastUsedAtAscCreatedAtAsc(ownerUserId, fixedNow))
                .thenReturn(List.of());

        RefreshToken created = refreshTokenService.createRefreshToken("new@example.com");

        assertEquals(ownerUserId, created.getAppUserId(), "input.email=new@example.com expected.userId=%s actual.userId=%s".formatted(ownerUserId, created.getAppUserId()));
        assertEquals("new@example.com", created.getEmail(), "input.email=new@example.com expected.email=new@example.com actual.email=%s".formatted(created.getEmail()));
        verify(refreshTokenRepository, never()).delete(any(RefreshToken.class));
        verify(refreshTokenRepository).save(any(RefreshToken.class));
    }

    @Test
    void verifyRefreshTokenThrowsWhenMissing() {
        Instant fixedNow = Instant.parse("2026-03-28T10:00:00Z");
        when(clock.instant()).thenReturn(fixedNow);
        when(refreshTokenRepository.findActiveByToken("missing-token", fixedNow)).thenReturn(Optional.empty());
        when(refreshTokenRepository.findByToken("missing-token")).thenReturn(Optional.empty());

        RuntimeException ex = assertThrows(RuntimeException.class, () -> refreshTokenService.verifyRefreshToken("missing-token"));
        assertEquals("Refresh token not found", ex.getMessage(), "input.token=missing-token expected.message='Refresh token not found' actual.message='%s'".formatted(ex.getMessage()));
    }

    @Test
    void verifyRefreshTokenDeletesAndThrowsWhenExpired() {
        Instant fixedNow = Instant.parse("2026-03-28T10:00:00Z");
        RefreshToken expired = RefreshToken.builder()
                .token("expired-token")
                .appUserId(UUID.fromString("00000000-0000-0000-0000-000000000103"))
                .email("user@example.com")
                .expiryDate(fixedNow.minusSeconds(5))
                .build();
        when(refreshTokenRepository.findActiveByToken("expired-token", fixedNow)).thenReturn(Optional.empty());
        when(refreshTokenRepository.findByToken("expired-token")).thenReturn(Optional.of(expired));
        when(clock.instant()).thenReturn(fixedNow);

        RuntimeException ex = assertThrows(RuntimeException.class, () -> refreshTokenService.verifyRefreshToken("expired-token"));
        assertEquals("Refresh token expired", ex.getMessage(), "input.token=expired-token expected.message='Refresh token expired' actual.message='%s'".formatted(ex.getMessage()));
        verify(refreshTokenRepository).delete(expired);
    }

    @Test
    void verifyRefreshTokenReturnsTokenWhenValid() {
        Instant fixedNow = Instant.parse("2026-03-28T10:00:00Z");
        RefreshToken valid = RefreshToken.builder()
                .token("valid-token")
                .appUserId(UUID.fromString("00000000-0000-0000-0000-000000000104"))
                .email("user@example.com")
                .expiryDate(fixedNow.plusSeconds(600))
                .build();
        when(refreshTokenRepository.findActiveByToken("valid-token", fixedNow)).thenReturn(Optional.of(valid));
        when(clock.instant()).thenReturn(fixedNow);

        RefreshToken result = refreshTokenService.verifyRefreshToken("valid-token");

        assertEquals(valid, result, "input.token=valid-token expected.result=storedToken actual.result=%s".formatted(result));
        verify(refreshTokenRepository, never()).delete(valid);
        verify(refreshTokenRepository, never()).findByToken("valid-token");
    }

    @Test
    void rotateRefreshTokenKeepsSameSessionIdAndSavesInPlace() {
        Instant fixedNow = Instant.parse("2026-03-28T12:00:00Z");
        when(clock.instant()).thenReturn(fixedNow);
        RefreshToken oldToken = RefreshToken.builder()
                .id(UUID.fromString("00000000-0000-0000-0000-000000000111"))
                .token("old")
                .appUserId(UUID.fromString("00000000-0000-0000-0000-000000000105"))
                .email("user@example.com")
                .createdAt(fixedNow.minusSeconds(120))
                .lastUsedAt(fixedNow.minusSeconds(60))
                .expiryDate(fixedNow.plusSeconds(60))
                .build();
        when(refreshTokenRepository.save(any(RefreshToken.class))).thenAnswer(invocation -> invocation.getArgument(0));

        RefreshToken newToken = refreshTokenService.rotateRefreshToken(oldToken);

        assertNotNull(newToken.getToken(), "input.oldToken=old expected.newToken!=null actual.newToken=null");
        assertEquals(UUID.fromString("00000000-0000-0000-0000-000000000111"), newToken.getId(),
                "expected.sessionIdToStayStable=true actual.sessionId=%s".formatted(newToken.getId()));
        assertEquals("user@example.com", newToken.getEmail(), "input.oldToken.email=user@example.com expected.newEmail=user@example.com actual.newEmail=%s".formatted(newToken.getEmail()));
        assertEquals(fixedNow, newToken.getLastUsedAt(),
                "expected.lastUsedAt=%s actual.lastUsedAt=%s".formatted(fixedNow, newToken.getLastUsedAt()));
        verify(refreshTokenRepository, never()).delete(oldToken);
        verify(refreshTokenRepository).save(any(RefreshToken.class));
    }

    @Test
    void createRefreshTokenEvictsOldestSessionsWhenLimitExceeded() {
        Instant fixedNow = Instant.parse("2026-03-28T13:00:00Z");
        UUID ownerUserId = UUID.fromString("00000000-0000-0000-0000-000000000106");
        RefreshTokenService limitedService = new RefreshTokenService(
                refreshTokenRepository,
                userRepository,
                clock,
                RefreshTokenService.DEFAULT_REFRESH_TOKEN_DURATION_MS,
                2
        );
        RefreshToken oldestSession = buildSession(
                "00000000-0000-0000-0000-000000000201",
                ownerUserId,
                "user@example.com",
                fixedNow.minusSeconds(600),
                fixedNow.minusSeconds(300),
                fixedNow.plusSeconds(60)
        );
        RefreshToken newerSession = buildSession(
                "00000000-0000-0000-0000-000000000202",
                ownerUserId,
                "user@example.com",
                fixedNow.minusSeconds(500),
                fixedNow.minusSeconds(100),
                fixedNow.plusSeconds(120)
        );
        AtomicReference<RefreshToken> savedSessionRef = new AtomicReference<>();

        when(clock.instant()).thenReturn(fixedNow);
        when(userRepository.findByWho_Email("user@example.com")).thenReturn(Optional.of(buildUser(ownerUserId, "user@example.com")));
        when(refreshTokenRepository.save(any(RefreshToken.class))).thenAnswer(invocation -> {
            RefreshToken saved = invocation.getArgument(0);
            saved.setId(UUID.fromString("00000000-0000-0000-0000-000000000203"));
            savedSessionRef.set(saved);
            return saved;
        });
        when(refreshTokenRepository.findAllByAppUserIdAndExpiryDateAfterOrderByLastUsedAtAscCreatedAtAsc(ownerUserId, fixedNow))
                .thenAnswer(invocation -> List.of(oldestSession, newerSession, savedSessionRef.get()));

        RefreshToken created = limitedService.createRefreshToken("user@example.com");

        assertEquals(UUID.fromString("00000000-0000-0000-0000-000000000203"), created.getId(),
                "expected.createdSessionId=...203 actual.createdSessionId=%s".formatted(created.getId()));
        verify(refreshTokenRepository).delete(oldestSession);
        verify(refreshTokenRepository, never()).delete(newerSession);
    }

    @Test
    void createRefreshTokenDoesNotCountDuplicateUserAgentGroupsAgainstLimit() {
        Instant fixedNow = Instant.parse("2026-03-28T13:15:00Z");
        UUID ownerUserId = UUID.fromString("00000000-0000-0000-0000-000000000107");
        RefreshTokenService limitedService = new RefreshTokenService(
                refreshTokenRepository,
                userRepository,
                clock,
                RefreshTokenService.DEFAULT_REFRESH_TOKEN_DURATION_MS,
                2
        );
        RefreshToken oldestPythonSession = buildSession(
                "00000000-0000-0000-0000-000000000211",
                ownerUserId,
                "user@example.com",
                fixedNow.minusSeconds(900),
                fixedNow.minusSeconds(300),
                fixedNow.plusSeconds(60)
        );
        oldestPythonSession.setUserAgent("python-requests/2.32.5");
        RefreshToken newerPythonSession = buildSession(
                "00000000-0000-0000-0000-000000000212",
                ownerUserId,
                "user@example.com",
                fixedNow.minusSeconds(850),
                fixedNow.minusSeconds(200),
                fixedNow.plusSeconds(90)
        );
        newerPythonSession.setUserAgent("python-requests/2.32.5");
        AtomicReference<RefreshToken> savedSessionRef = new AtomicReference<>();

        when(clock.instant()).thenReturn(fixedNow);
        when(userRepository.findByWho_Email("user@example.com")).thenReturn(Optional.of(buildUser(ownerUserId, "user@example.com")));
        when(refreshTokenRepository.save(any(RefreshToken.class))).thenAnswer(invocation -> {
            RefreshToken saved = invocation.getArgument(0);
            saved.setId(UUID.fromString("00000000-0000-0000-0000-000000000213"));
            saved.setUserAgent("Firefox on Linux");
            savedSessionRef.set(saved);
            return saved;
        });
        when(refreshTokenRepository.findAllByAppUserIdAndExpiryDateAfterOrderByLastUsedAtAscCreatedAtAsc(ownerUserId, fixedNow))
                .thenAnswer(invocation -> List.of(oldestPythonSession, newerPythonSession, savedSessionRef.get()));

        RefreshToken created = limitedService.createRefreshToken("user@example.com", "Firefox on Linux");

        assertEquals(UUID.fromString("00000000-0000-0000-0000-000000000213"), created.getId(),
                "expected.createdSessionId=...213 actual.createdSessionId=%s".formatted(created.getId()));
        verify(refreshTokenRepository, never()).delete(oldestPythonSession);
        verify(refreshTokenRepository, never()).delete(newerPythonSession);
    }

    @Test
    void getActiveSessionsMarksCurrentSession() {
        Instant fixedNow = Instant.parse("2026-03-28T14:00:00Z");
        UUID ownerUserId = UUID.fromString("00000000-0000-0000-0000-000000000108");
        RefreshToken currentSession = buildSession(
                "00000000-0000-0000-0000-000000000301",
                ownerUserId,
                "user@example.com",
                fixedNow.minusSeconds(400),
                fixedNow.minusSeconds(20),
                fixedNow.plusSeconds(300)
        );
        currentSession.setUserAgent("Firefox on Linux");
        RefreshToken anotherSession = buildSession(
                "00000000-0000-0000-0000-000000000302",
                ownerUserId,
                "user@example.com",
                fixedNow.minusSeconds(800),
                fixedNow.minusSeconds(200),
                fixedNow.plusSeconds(120)
        );

        when(clock.instant()).thenReturn(fixedNow);
        when(userRepository.findByWho_Email("user@example.com")).thenReturn(Optional.of(buildUser(ownerUserId, "user@example.com")));
        when(refreshTokenRepository.findActiveByToken("current-raw-token", fixedNow)).thenReturn(Optional.of(currentSession));
        when(refreshTokenRepository.findAllByAppUserIdAndExpiryDateAfterOrderByLastUsedAtDescCreatedAtDesc(ownerUserId, fixedNow))
                .thenReturn(List.of(currentSession, anotherSession));

        UserSessionsResponse response = refreshTokenService.getActiveSessions("user@example.com", "current-raw-token");

        assertEquals(2, response.getActiveSessionCount(),
                "expected.activeSessionCount=2 actual.activeSessionCount=%s".formatted(response.getActiveSessionCount()));
        assertEquals(RefreshTokenService.DEFAULT_MAX_ACTIVE_SESSIONS_PER_USER, response.getMaxActiveSessions(),
                "expected.maxActiveSessions=%s actual.maxActiveSessions=%s"
                        .formatted(RefreshTokenService.DEFAULT_MAX_ACTIVE_SESSIONS_PER_USER, response.getMaxActiveSessions()));
        assertTrue(response.getSessions().get(0).isCurrent(), "expected.firstSession.current=true actual=false");
        assertEquals("Firefox on Linux", response.getSessions().get(0).getClient(),
                "expected.client=Firefox on Linux actual.client=%s".formatted(response.getSessions().get(0).getClient()));
        assertEquals(1, response.getSessions().get(0).getSessionCount(),
                "expected.sessionCount=1 actual.sessionCount=%s".formatted(response.getSessions().get(0).getSessionCount()));
        assertFalse(response.getSessions().get(1).isCurrent(), "expected.secondSession.current=false actual=true");
    }

    @Test
    void getActiveSessionsGroupsSessionsWithSameUserAgent() {
        Instant fixedNow = Instant.parse("2026-03-28T14:30:00Z");
        UUID ownerUserId = UUID.fromString("00000000-0000-0000-0000-000000000109");
        RefreshToken latestPythonSession = buildSession(
                "00000000-0000-0000-0000-000000000311",
                ownerUserId,
                "user@example.com",
                fixedNow.minusSeconds(900),
                fixedNow.minusSeconds(30),
                fixedNow.plusSeconds(300)
        );
        latestPythonSession.setUserAgent("python-requests/2.32.5");
        RefreshToken olderPythonSession = buildSession(
                "00000000-0000-0000-0000-000000000312",
                ownerUserId,
                "user@example.com",
                fixedNow.minusSeconds(1800),
                fixedNow.minusSeconds(120),
                fixedNow.plusSeconds(240)
        );
        olderPythonSession.setUserAgent("python-requests/2.32.5");

        when(clock.instant()).thenReturn(fixedNow);
        when(userRepository.findByWho_Email("user@example.com")).thenReturn(Optional.of(buildUser(ownerUserId, "user@example.com")));
        when(refreshTokenRepository.findAllByAppUserIdAndExpiryDateAfterOrderByLastUsedAtDescCreatedAtDesc(ownerUserId, fixedNow))
                .thenReturn(List.of(latestPythonSession, olderPythonSession));

        UserSessionsResponse response = refreshTokenService.getActiveSessions("user@example.com", null);

        assertEquals(1, response.getActiveSessionCount(),
                "expected.activeSessionCount=1 actual=%s".formatted(response.getActiveSessionCount()));
        assertEquals(1, response.getSessions().size(),
                "expected.groupedSessionCount=1 actual=%s".formatted(response.getSessions().size()));
        assertEquals("Python Requests 2.32.5", response.getSessions().get(0).getClient(),
                "expected.client=Python Requests 2.32.5 actual=%s".formatted(response.getSessions().get(0).getClient()));
        assertEquals(2, response.getSessions().get(0).getSessionCount(),
                "expected.sessionCount=2 actual=%s".formatted(response.getSessions().get(0).getSessionCount()));
        assertEquals(latestPythonSession.getId(), response.getSessions().get(0).getId(),
                "expected.representativeSessionId=%s actual=%s".formatted(latestPythonSession.getId(), response.getSessions().get(0).getId()));
    }

    @Test
    void terminateOwnedSessionDeletesOwnedRecordAndReturnsCurrentFlag() {
        Instant fixedNow = Instant.parse("2026-03-28T15:00:00Z");
        UUID ownerUserId = UUID.fromString("00000000-0000-0000-0000-000000000110");
        UUID sessionId = UUID.fromString("00000000-0000-0000-0000-000000000401");
        RefreshToken currentSession = buildSession(
                "00000000-0000-0000-0000-000000000401",
                ownerUserId,
                "user@example.com",
                fixedNow.minusSeconds(500),
                fixedNow.minusSeconds(30),
                fixedNow.plusSeconds(300)
        );

        when(clock.instant()).thenReturn(fixedNow);
        when(userRepository.findByWho_Email("user@example.com")).thenReturn(Optional.of(buildUser(ownerUserId, "user@example.com")));
        when(refreshTokenRepository.findByIdAndAppUserId(sessionId, ownerUserId)).thenReturn(Optional.of(currentSession));
        when(refreshTokenRepository.findActiveByToken("current-raw-token", fixedNow)).thenReturn(Optional.of(currentSession));
        when(refreshTokenRepository.findAllByAppUserIdAndExpiryDateAfterOrderByLastUsedAtDescCreatedAtDesc(ownerUserId, fixedNow))
                .thenReturn(List.of(currentSession));

        boolean currentSessionTerminated = refreshTokenService.terminateOwnedSession(
                "user@example.com",
                sessionId,
                "current-raw-token"
        );

        assertTrue(currentSessionTerminated, "expected.currentSessionTerminated=true actual=false");
        verify(refreshTokenRepository).delete(currentSession);
    }

    @Test
    void terminateOwnedSessionDeletesWholeGroupedUserAgentCluster() {
        Instant fixedNow = Instant.parse("2026-03-28T15:30:00Z");
        UUID ownerUserId = UUID.fromString("00000000-0000-0000-0000-000000000111");
        UUID sessionId = UUID.fromString("00000000-0000-0000-0000-000000000411");
        RefreshToken currentSession = buildSession(
                "00000000-0000-0000-0000-000000000411",
                ownerUserId,
                "user@example.com",
                fixedNow.minusSeconds(500),
                fixedNow.minusSeconds(30),
                fixedNow.plusSeconds(300)
        );
        currentSession.setUserAgent("python-requests/2.32.5");
        RefreshToken siblingSession = buildSession(
                "00000000-0000-0000-0000-000000000412",
                ownerUserId,
                "user@example.com",
                fixedNow.minusSeconds(900),
                fixedNow.minusSeconds(90),
                fixedNow.plusSeconds(240)
        );
        siblingSession.setUserAgent("python-requests/2.32.5");

        when(clock.instant()).thenReturn(fixedNow);
        when(userRepository.findByWho_Email("user@example.com")).thenReturn(Optional.of(buildUser(ownerUserId, "user@example.com")));
        when(refreshTokenRepository.findByIdAndAppUserId(sessionId, ownerUserId)).thenReturn(Optional.of(currentSession));
        when(refreshTokenRepository.findActiveByToken("current-raw-token", fixedNow)).thenReturn(Optional.of(currentSession));
        when(refreshTokenRepository.findAllByAppUserIdAndExpiryDateAfterOrderByLastUsedAtDescCreatedAtDesc(ownerUserId, fixedNow))
                .thenReturn(List.of(currentSession, siblingSession));

        boolean currentSessionTerminated = refreshTokenService.terminateOwnedSession(
                "user@example.com",
                sessionId,
                "current-raw-token"
        );

        assertTrue(currentSessionTerminated, "expected.currentSessionTerminated=true actual=false");
        verify(refreshTokenRepository).delete(currentSession);
        verify(refreshTokenRepository).delete(siblingSession);
    }

    @Test
    void invalidateDeletesByToken() {
        refreshTokenService.invalidate("to-invalidate");

        verify(refreshTokenRepository).deleteByToken("to-invalidate");
    }

    @Test
    void isAccessSessionActiveReturnsTrueOnlyForLiveOwnedSession() {
        Instant fixedNow = Instant.parse("2026-03-28T16:00:00Z");
        UUID ownerUserId = UUID.fromString("00000000-0000-0000-0000-000000000112");
        UUID sessionId = UUID.fromString("00000000-0000-0000-0000-000000000421");
        when(clock.instant()).thenReturn(fixedNow);
        when(userRepository.findByWho_Email("user@example.com")).thenReturn(Optional.of(buildUser(ownerUserId, "user@example.com")));
        when(refreshTokenRepository.findByIdAndAppUserIdAndExpiryDateAfter(sessionId, ownerUserId, fixedNow))
                .thenReturn(Optional.of(buildSession(
                        "00000000-0000-0000-0000-000000000421",
                        ownerUserId,
                        "user@example.com",
                        fixedNow.minusSeconds(30),
                        fixedNow.minusSeconds(10),
                        fixedNow.plusSeconds(300)
                )));

        boolean active = refreshTokenService.isAccessSessionActive("user@example.com", sessionId);

        assertTrue(active, "expected.activeSession=true actual=false");
    }

    private static RefreshToken buildSession(
            String sessionId,
            UUID appUserId,
            String email,
            Instant createdAt,
            Instant lastUsedAt,
            Instant expiryDate
    ) {
        RefreshToken refreshToken = new RefreshToken();
        refreshToken.setId(UUID.fromString(sessionId));
        refreshToken.setAppUserId(appUserId);
        refreshToken.setEmail(email);
        refreshToken.setCreatedAt(createdAt);
        refreshToken.setLastUsedAt(lastUsedAt);
        refreshToken.setExpiryDate(expiryDate);
        refreshToken.setToken("raw-" + sessionId);
        return refreshToken;
    }

    private static AppUser buildUser(UUID userId, String email) {
        AppUser appUser = new AppUser();
        appUser.setId(userId);
        return appUser;
    }
}
