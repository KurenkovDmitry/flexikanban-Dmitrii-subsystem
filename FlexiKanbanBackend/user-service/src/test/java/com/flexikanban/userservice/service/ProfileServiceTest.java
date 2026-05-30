package com.flexikanban.userservice.service;

import com.flexikanban.userservice.dto.UpdateUserRequest;
import com.flexikanban.userservice.dto.UserProfileResponse;
import com.flexikanban.userservice.dto.UserSessionsResponse;
import com.flexikanban.userservice.model.AppUser;
import com.flexikanban.userservice.model.Roles;
import com.flexikanban.userservice.model.Who;
import com.flexikanban.userservice.outbox.OutboxAggregateType;
import com.flexikanban.userservice.outbox.OutboxEventType;
import com.flexikanban.userservice.outbox.OutboxService;
import com.flexikanban.userservice.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.multipart.MultipartFile;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProfileServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordService passwordService;

    @Mock
    private OutboxService outboxService;

    @Mock
    private AvatarStorageService avatarStorageService;

    @Mock
    private Clock clock;

    @Mock
    private RefreshTokenService refreshTokenService;

    @Mock
    private MultipartFile avatarFile;

    @InjectMocks
    private ProfileService profileService;

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void updateUserUpdatesNameFlagsAndSavesOutboxSnapshot() {
        String email = "profile@example.com";
        Instant consentInstant = Instant.parse("2026-03-29T10:15:30Z");
        AppUser user = buildUser(email);
        user.setName("Old Name");
        user.setSafeMode(false);
        user.setMarketingNewsletterSubscribed(false);
        user.setTechnicalNewsletterSubscribed(false);
        user.setRoles(withRoles("USER"));
        setAuthentication(email);

        when(userRepository.findByWho_Email(email)).thenReturn(Optional.of(user));
        when(userRepository.save(any(AppUser.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(clock.instant()).thenReturn(consentInstant);

        UpdateUserRequest request = new UpdateUserRequest();
        request.setName("New Name");
        request.setSafeMode(true);
        request.setMarketingNewsletterSubscribed(true);
        request.setTechnicalNewsletterSubscribed(true);

        AppUser updated = profileService.updateUser(request);

        assertEquals("New Name", updated.getName(), "input.name=New Name expected.updatedName=New Name actual.updatedName=%s".formatted(updated.getName()));
        assertTrue(updated.isSafeMode(), "input.safeMode=true expected.updatedSafeMode=true actual.updatedSafeMode=false");
        assertTrue(updated.isMarketingNewsletterSubscribed(), "input.marketingNewsletter=true expected.updatedMarketingNewsletter=true actual.updatedMarketingNewsletter=false");
        assertTrue(updated.isTechnicalNewsletterSubscribed(), "input.technicalNewsletter=true expected.updatedTechnicalNewsletter=true actual.updatedTechnicalNewsletter=false");
        assertEquals(LocalDateTime.ofInstant(consentInstant, ZoneOffset.UTC), updated.getMarketingConsentGivenAt(),
                "expected.marketingConsentGivenAt=%s actual=%s".formatted(
                        LocalDateTime.ofInstant(consentInstant, ZoneOffset.UTC),
                        updated.getMarketingConsentGivenAt()
                ));
        verify(passwordService, never()).setNewPassword(any(AppUser.class), any(String.class));
        verify(userRepository).save(user);

        ArgumentCaptor<AppUser> oldUserCaptor = ArgumentCaptor.forClass(AppUser.class);
        verify(outboxService).saveEvent(eq(OutboxAggregateType.USER), eq(user.getId().toString()), eq(OutboxEventType.UPDATED), eq(user), oldUserCaptor.capture());
        AppUser oldUser = oldUserCaptor.getValue();
        assertEquals("Old Name", oldUser.getName(), "input.originalName=Old Name expected.snapshotName=Old Name actual.snapshotName=%s".formatted(oldUser.getName()));
        assertFalse(oldUser.isSafeMode(), "input.originalSafeMode=false expected.snapshotSafeMode=false actual.snapshotSafeMode=true");
        assertFalse(oldUser.isTechnicalNewsletterSubscribed(), "input.originalTechnicalNewsletter=false expected.snapshotTechnicalNewsletter=false actual.snapshotTechnicalNewsletter=true");
        assertNull(oldUser.getMarketingConsentGivenAt(),
                "expected.snapshotMarketingConsentGivenAt=null actual=%s".formatted(oldUser.getMarketingConsentGivenAt()));
        assertNotSame(user.getWho(), oldUser.getWho(), "snapshot.who must be copied into a separate instance");
        assertNotSame(user.getRoles(), oldUser.getRoles(), "snapshot.roles must be copied into a separate instance");
    }

    @Test
    void updateUserKeepsExistingMarketingConsentTimestampForRepeatedOptIn() {
        String email = "consent@example.com";
        LocalDateTime originalConsent = LocalDateTime.of(2026, 3, 10, 8, 30);
        AppUser user = buildUser(email);
        user.setMarketingNewsletterSubscribed(true);
        user.setMarketingConsentGivenAt(originalConsent);
        setAuthentication(email);

        when(userRepository.findByWho_Email(email)).thenReturn(Optional.of(user));
        when(userRepository.save(any(AppUser.class))).thenAnswer(invocation -> invocation.getArgument(0));

        UpdateUserRequest request = new UpdateUserRequest();
        request.setMarketingNewsletterSubscribed(true);

        AppUser updated = profileService.updateUser(request);

        assertTrue(updated.isMarketingNewsletterSubscribed(), "expected.marketingNewsletterSubscribed=true actual=false");
        assertEquals(originalConsent, updated.getMarketingConsentGivenAt(),
                "expected.marketingConsentGivenAt=%s actual=%s".formatted(originalConsent, updated.getMarketingConsentGivenAt()));
    }

    @Test
    void updateUserClearsMarketingConsentTimestampOnOptOut() {
        String email = "optout@example.com";
        AppUser user = buildUser(email);
        user.setMarketingNewsletterSubscribed(true);
        user.setMarketingConsentGivenAt(LocalDateTime.of(2026, 3, 10, 8, 30));
        setAuthentication(email);

        when(userRepository.findByWho_Email(email)).thenReturn(Optional.of(user));
        when(userRepository.save(any(AppUser.class))).thenAnswer(invocation -> invocation.getArgument(0));

        UpdateUserRequest request = new UpdateUserRequest();
        request.setMarketingNewsletterSubscribed(false);

        AppUser updated = profileService.updateUser(request);

        assertFalse(updated.isMarketingNewsletterSubscribed(), "expected.marketingNewsletterSubscribed=false actual=true");
        assertNull(updated.getMarketingConsentGivenAt(),
                "expected.marketingConsentGivenAt=null actual=%s".formatted(updated.getMarketingConsentGivenAt()));
    }

    @Test
    void updateUserRejectsNullRequest() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> profileService.updateUser(null));
        assertEquals("Запрос на обновление профиля не должен быть null", ex.getMessage(),
                "expected.message='Запрос на обновление профиля не должен быть null' actual.message='%s'".formatted(ex.getMessage()));
    }

    @Test
    void updateUserWithPasswordDelegatesToPasswordService() {
        String email = "password@example.com";
        AppUser user = buildUser(email);
        setAuthentication(email);
        when(userRepository.findByWho_Email(email)).thenReturn(Optional.of(user));
        when(userRepository.save(any(AppUser.class))).thenAnswer(invocation -> invocation.getArgument(0));

        UpdateUserRequest request = new UpdateUserRequest();
        request.setPassword("StrongPass1");

        profileService.updateUser(request);

        verify(passwordService).setNewPassword(user, "StrongPass1");
    }

    @Test
    void updateUserWithAvatarStoresAvatarAndUpdatesUrl() {
        String email = "avatar@example.com";
        AppUser user = buildUser(email);
        setAuthentication(email);
        when(userRepository.findByWho_Email(email)).thenReturn(Optional.of(user));
        when(userRepository.save(any(AppUser.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(avatarFile.isEmpty()).thenReturn(false);
        when(avatarStorageService.storeAvatar(avatarFile, user.getId())).thenReturn("/avatars/" + user.getId() + "/new.png");

        UpdateUserRequest request = new UpdateUserRequest();
        AppUser updated = profileService.updateUser(request, avatarFile);

        assertEquals("/avatars/" + user.getId() + "/new.png", updated.getAvatarUrl(),
                "input.avatarStoredPath=/avatars/%s/new.png expected.avatarUrlUpdated=true actual.avatarUrl=%s".formatted(user.getId(), updated.getAvatarUrl()));
        verify(avatarStorageService).storeAvatar(avatarFile, user.getId());
    }

    @Test
    void deleteCurrentUserAvatarClearsAvatarUrlAndPublishesOutbox() {
        String email = "delete-avatar@example.com";
        AppUser user = buildUser(email);
        user.setAvatarUrl("/avatars/" + user.getId() + "/old.png");
        setAuthentication(email);

        when(userRepository.findByWho_Email(email)).thenReturn(Optional.of(user));
        when(userRepository.save(any(AppUser.class))).thenAnswer(invocation -> invocation.getArgument(0));

        profileService.deleteCurrentUserAvatar();

        assertNull(user.getAvatarUrl(), "expected.avatarUrl=null actual=%s".formatted(user.getAvatarUrl()));
        verify(avatarStorageService).deleteAllAvatars(user.getId());

        ArgumentCaptor<AppUser> oldUserCaptor = ArgumentCaptor.forClass(AppUser.class);
        verify(outboxService).saveEvent(eq(OutboxAggregateType.USER), eq(user.getId().toString()), eq(OutboxEventType.UPDATED), eq(user), oldUserCaptor.capture());
        assertEquals("/avatars/" + user.getId() + "/old.png", oldUserCaptor.getValue().getAvatarUrl(),
                "expected.snapshotAvatarUrl=/avatars/%s/old.png actual=%s".formatted(user.getId(), oldUserCaptor.getValue().getAvatarUrl()));
        verify(userRepository).save(user);
    }

    @Test
    void deleteCurrentUserAvatarIsIdempotentWhenAvatarAlreadyMissing() {
        String email = "delete-avatar-empty@example.com";
        AppUser user = buildUser(email);
        setAuthentication(email);

        when(userRepository.findByWho_Email(email)).thenReturn(Optional.of(user));

        profileService.deleteCurrentUserAvatar();

        verify(avatarStorageService).deleteAllAvatars(user.getId());
        verify(outboxService, never()).saveEvent(any(), any(), any(), any(), any());
        verify(userRepository, never()).save(any(AppUser.class));
    }

    @Test
    void updateUserThrowsWhenCurrentUserMissing() {
        String email = "missing@example.com";
        setAuthentication(email);
        when(userRepository.findByWho_Email(email)).thenReturn(Optional.empty());

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> profileService.updateUser(new UpdateUserRequest()));
        assertEquals("Пользователь не найден", ex.getMessage(), "input.email=missing@example.com expected.message='Пользователь не найден' actual.message='%s'".formatted(ex.getMessage()));
    }

    @Test
    void getCurrentProfileReturnsCollectionRoles() {
        String email = "roles@example.com";
        AppUser user = buildUser(email);
        Roles roles = new Roles();
        roles.setAppUserRole(Map.of("roles", List.of("USER", "ADMIN")));
        user.setRoles(roles);
        setAuthentication(email);
        when(userRepository.findByWho_Email(email)).thenReturn(Optional.of(user));

        UserProfileResponse response = profileService.getCurrentProfile();

        assertNotNull(response, "input.user=roles@example.com expected.response!=null actual.response=null");
        assertEquals(List.of("USER", "ADMIN"), response.getRoles(),
                "input.roles=[USER,ADMIN] expected.responseRoles=[USER,ADMIN] actual.responseRoles=%s".formatted(response.getRoles()));
    }

    @Test
    void getCurrentProfileReturnsTechnicalNewsletterFlag() {
        String email = "tech@example.com";
        AppUser user = buildUser(email);
        user.setTechnicalNewsletterSubscribed(true);
        setAuthentication(email);
        when(userRepository.findByWho_Email(email)).thenReturn(Optional.of(user));

        UserProfileResponse response = profileService.getCurrentProfile();

        assertTrue(response.isTechnicalNewsletterSubscribed(),
                "expected.technicalNewsletterSubscribed=true actual=false");
    }

    @Test
    void getCurrentProfileReturnsSingleRoleFromString() {
        String email = "single-role@example.com";
        AppUser user = buildUser(email);
        Roles roles = new Roles();
        roles.setAppUserRole(Map.of("roles", "ADMIN"));
        user.setRoles(roles);
        setAuthentication(email);
        when(userRepository.findByWho_Email(email)).thenReturn(Optional.of(user));

        UserProfileResponse response = profileService.getCurrentProfile();

        assertEquals(List.of("ADMIN"), response.getRoles(),
                "input.roles='ADMIN' expected.responseRoles=[ADMIN] actual.responseRoles=%s".formatted(response.getRoles()));
    }

    @Test
    void getCurrentProfileReturnsEmptyRolesWhenStructureInvalid() {
        String email = "empty-role@example.com";
        AppUser user = buildUser(email);
        Roles roles = new Roles();
        roles.setAppUserRole(Map.of("roles", 123));
        user.setRoles(roles);
        setAuthentication(email);
        when(userRepository.findByWho_Email(email)).thenReturn(Optional.of(user));

        UserProfileResponse response = profileService.getCurrentProfile();

        assertTrue(response.getRoles().isEmpty(),
                "input.roles=123 expected.responseRoles=[] actual.responseRoles=%s".formatted(response.getRoles()));
    }

    @Test
    void getCurrentProfileThrowsWhenAuthenticationMissing() {
        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> profileService.getCurrentProfile());
        assertEquals("Текущий пользователь не аутентифицирован", ex.getMessage(),
                "expected.message='Текущий пользователь не аутентифицирован' actual.message='%s'".formatted(ex.getMessage()));
    }

    @Test
    void getCurrentSessionsDelegatesToRefreshTokenService() {
        String email = "sessions@example.com";
        AppUser user = buildUser(email);
        UserSessionsResponse expectedResponse = UserSessionsResponse.success(List.of(), 5);
        setAuthentication(email);
        when(userRepository.findByWho_Email(email)).thenReturn(Optional.of(user));
        when(refreshTokenService.getActiveSessions(email, "current-refresh-token")).thenReturn(expectedResponse);

        UserSessionsResponse actualResponse = profileService.getCurrentSessions("current-refresh-token");

        assertEquals(expectedResponse, actualResponse,
                "expected.sessionResponseDelegated=true actual.response=%s".formatted(actualResponse));
    }

    @Test
    void terminateCurrentUserSessionDelegatesToRefreshTokenService() {
        String email = "terminate@example.com";
        AppUser user = buildUser(email);
        UUID sessionId = UUID.fromString("00000000-0000-0000-0000-000000000777");
        setAuthentication(email);
        when(userRepository.findByWho_Email(email)).thenReturn(Optional.of(user));
        when(refreshTokenService.terminateOwnedSession(email, sessionId, "current-refresh-token")).thenReturn(true);

        boolean currentSessionTerminated = profileService.terminateCurrentUserSession(sessionId, "current-refresh-token");

        assertTrue(currentSessionTerminated, "expected.currentSessionTerminated=true actual=false");
    }

    private static void setAuthentication(String email) {
        SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken(email, null));
    }

    private static AppUser buildUser(String email) {
        AppUser user = new AppUser();
        user.setId(UUID.randomUUID());
        user.setName("Original");
        user.setEnable(true);
        user.setLocked(false);
        user.setEndedGame(false);
        user.setSafeMode(false);
        user.setMarketingNewsletterSubscribed(false);
        user.setTechnicalNewsletterSubscribed(false);
        user.setMarketingConsentGivenAt(null);

        Who who = new Who();
        who.setEmail(email);
        who.setAppUser(user);
        who.setId(user.getId());
        user.setWho(who);
        return user;
    }

    private static Roles withRoles(String role) {
        Roles roles = new Roles();
        roles.setAppUserRole(Map.of("roles", List.of(role)));
        return roles;
    }
}
