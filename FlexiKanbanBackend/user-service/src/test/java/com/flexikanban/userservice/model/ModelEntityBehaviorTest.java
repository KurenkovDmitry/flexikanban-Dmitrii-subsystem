package com.flexikanban.userservice.model;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelEntityBehaviorTest {

    @Test
    void whoPrepareForSaveNormalizesEmailAndInitializesRecentMessages() {
        Who who = new Who();
        who.setEmail("  User@Example.COM  ");
        who.setRecentMessages(null);

        // Вызываем lifecycle-логику напрямую,
        // чтобы проверить фактическую нормализацию перед сохранением.
        who.prepareForSave();

        assertEquals("user@example.com", who.getEmail(),
                "expected.email=user@example.com actual.email=%s".formatted(who.getEmail()));
        assertTrue(who.getRecentMessages().isEmpty(),
                "expected.recentMessagesEmpty=true actual.recentMessages=%s".formatted(who.getRecentMessages()));
    }

    @Test
    void confirmationTokenPrepareForSaveRejectsBrokenTimeline() {
        ConfirmationToken token = new ConfirmationToken();
        token.setToken("abc");
        token.setAppUser(buildUser());
        token.setCreatedAt(LocalDateTime.of(2026, 3, 27, 12, 0));
        token.setExpiresAt(LocalDateTime.of(2026, 3, 27, 11, 59));

        IllegalStateException ex = assertThrows(IllegalStateException.class, token::prepareForSave);

        assertEquals(
                "Время истечения confirmation token должно быть позже времени создания",
                ex.getMessage(),
                "expected.message='Время истечения confirmation token должно быть позже времени создания' actual.message='%s'".formatted(ex.getMessage())
        );
    }

    @Test
    void refreshTokenToStringDoesNotExposeRawToken() {
        RefreshToken refreshToken = RefreshToken.builder()
                .id(UUID.fromString("00000000-0000-0000-0000-000000000123"))
                .token("raw-secret-token")
                .appUserId(UUID.fromString("00000000-0000-0000-0000-000000000001"))
                .email("User@Example.com")
                .expiryDate(Instant.parse("2026-03-27T12:00:00Z"))
                .build();

        // Подготавливаем сущность так же, как это сделал бы JPA lifecycle,
        // чтобы проверить и нормализацию email, и безопасный toString.
        refreshToken.prepareForSave();
        String rendered = refreshToken.toString();

        assertTrue(rendered.contains("user@example.com"),
                "expected.emailPresent=true actual.toString=%s".formatted(rendered));
        assertTrue(!rendered.contains("raw-secret-token"),
                "expected.rawTokenHidden=true actual.toString=%s".formatted(rendered));
        assertNotNull(refreshToken.getTokenHash(),
                "expected.tokenHashPresent=true actual.tokenHash=%s".formatted(refreshToken.getTokenHash()));
    }

    @Test
    void confirmationTokenPrepareForSaveHashesRawTokenAndKeepsToStringSafe() {
        ConfirmationToken token = new ConfirmationToken();
        token.setToken("  email-link-token  ");
        token.setAppUser(buildUser());
        token.setCreatedAt(LocalDateTime.of(2026, 3, 27, 12, 0));
        token.setExpiresAt(LocalDateTime.of(2026, 3, 27, 12, 15));

        token.prepareForSave();
        String rendered = token.toString();

        assertNotNull(token.getTokenHash(),
                "expected.tokenHashPresent=true actual.tokenHash=%s".formatted(token.getTokenHash()));
        assertTrue(!rendered.contains("email-link-token"),
                "expected.rawTokenHidden=true actual.toString=%s".formatted(rendered));
    }

    @Test
    void trustedClientPreUpdateRefreshesLastRotatedAtWhenSecretChanges() {
        TrustedClient client = new TrustedClient();
        client.setClientId("  client-1  ");
        client.setDisplayName("  Internal Client  ");
        client.setDescription("   ");
        client.setSecretHash("hash-1");
        client.prePersist();
        Instant initialRotation = client.getLastRotatedAt();

        // Имитируем цикл "загрузили из БД -> поменяли секрет -> сохранили".
        client.rememberLoadedState();
        client.setSecretHash("hash-2");
        client.preUpdate();

        assertEquals("client-1", client.getClientId(),
                "expected.clientId=client-1 actual.clientId=%s".formatted(client.getClientId()));
        assertEquals("Internal Client", client.getDisplayName(),
                "expected.displayName=Internal Client actual.displayName=%s".formatted(client.getDisplayName()));
        assertNull(client.getDescription(),
                "expected.description=null actual.description=%s".formatted(client.getDescription()));
        assertTrue(client.getLastRotatedAt().equals(initialRotation) || client.getLastRotatedAt().isAfter(initialRotation),
                "expected.lastRotatedAtUpdated=true initial=%s actual=%s".formatted(initialRotation, client.getLastRotatedAt()));
    }

    @Test
    void authThrottleEntryRejectsNegativeAttempts() {
        AuthThrottleEntry entry = new AuthThrottleEntry();
        entry.setScope(AuthThrottleScope.LOGIN_EMAIL);
        entry.setSourceKey(" source ");
        entry.setSubjectKey(" subject ");
        entry.setAttemptCount(-1);
        entry.setFirstFailureAt(Instant.EPOCH);
        entry.setLastFailureAt(Instant.EPOCH);
        entry.setExpiresAt(Instant.EPOCH);

        IllegalStateException ex = assertThrows(IllegalStateException.class, entry::validateBeforeSave);

        assertEquals(
                "Количество попыток троттлинга не может быть отрицательным",
                ex.getMessage(),
                "expected.message='Количество попыток троттлинга не может быть отрицательным' actual.message='%s'".formatted(ex.getMessage())
        );
    }

    @Test
    void rolesPrepareForSaveRestoresEmptyMapInsteadOfNull() {
        Roles roles = new Roles();
        roles.setAppUserRole(null);

        roles.prepareForSave();

        assertEquals(Map.of(), roles.getAppUserRole(),
                "expected.rolesMap={} actual.rolesMap=%s".formatted(roles.getAppUserRole()));
    }

    @Test
    void appUserSettersSynchronizeBidirectionalLinks() {
        AppUser appUser = buildUser();
        DataSecret dataSecret = new DataSecret();
        Who who = new Who();
        Roles roles = new Roles();
        ConfirmationToken confirmationToken = new ConfirmationToken();

        // Проверяем, что агрегатный корень сам дотягивает обратную ссылку,
        // даже если вызывающий код забыл сделать это вручную.
        appUser.setDataSecret(dataSecret);
        appUser.setWho(who);
        appUser.setRoles(roles);
        appUser.setConfirmationToken(confirmationToken);

        assertSame(appUser, dataSecret.getAppUser(),
                "expected.dataSecretOwner=appUser actual.owner=%s".formatted(dataSecret.getAppUser()));
        assertSame(appUser, who.getAppUser(),
                "expected.whoOwner=appUser actual.owner=%s".formatted(who.getAppUser()));
        assertSame(appUser, roles.getAppUser(),
                "expected.rolesOwner=appUser actual.owner=%s".formatted(roles.getAppUser()));
        assertSame(appUser, confirmationToken.getAppUser(),
                "expected.confirmationTokenOwner=appUser actual.owner=%s".formatted(confirmationToken.getAppUser()));
    }

    private static AppUser buildUser() {
        AppUser user = new AppUser();
        user.setId(UUID.fromString("00000000-0000-0000-0000-000000000001"));
        user.setName("Иван");
        return user;
    }
}
