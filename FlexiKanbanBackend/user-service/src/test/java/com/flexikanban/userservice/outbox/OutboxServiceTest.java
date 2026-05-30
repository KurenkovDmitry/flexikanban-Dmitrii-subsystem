package com.flexikanban.userservice.outbox;

import com.flexikanban.userservice.model.AppUser;
import com.flexikanban.userservice.model.Roles;
import com.flexikanban.userservice.model.Who;
import com.flexikanban.userservice.proto.User;
import com.flexikanban.userservice.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OutboxServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private OutboxRepository outboxRepository;

    @Test
    void saveEventPersistsTypedOutboxRecordWithSerializedRoles() throws Exception {
        OutboxService outboxService = new OutboxService(userRepository, outboxRepository);
        AppUser oldUser = buildUser("before@example.com");
        AppUser user = buildUser("typed@example.com");

        outboxService.saveEvent(OutboxAggregateType.USER, user.getId().toString(), OutboxEventType.UPDATED, user, oldUser);

        ArgumentCaptor<OutboxEvent> eventCaptor = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(outboxRepository).save(eventCaptor.capture());

        OutboxEvent persistedEvent = eventCaptor.getValue();
        assertEquals(OutboxAggregateType.USER, persistedEvent.getAggregateType(),
                "expected.aggregateType=USER actual.aggregateType=%s".formatted(persistedEvent.getAggregateType()));
        assertEquals(OutboxEventType.UPDATED, persistedEvent.getType(),
                "expected.eventType=UPDATED actual.eventType=%s".formatted(persistedEvent.getType()));
        assertNotNull(persistedEvent.getPayloadAfterBase64(), "expected.payloadAfterBase64!=null actual.payloadAfterBase64=null");

        User payload = User.parseFrom(persistedEvent.getPayloadAfter());
        assertEquals("typed@example.com", payload.getEmail(),
                "expected.payloadEmail=typed@example.com actual.payloadEmail=%s".formatted(payload.getEmail()));
        assertEquals("USER", payload.getRolesOrDefault("roles", ""),
                "expected.payloadRole=USER actual.payloadRole=%s".formatted(payload.getRolesOrDefault("roles", "")));
        assertTrue(payload.getTechnicalNewsletterSubscribed(),
                "expected.payloadTechnicalNewsletter=true actual.payloadTechnicalNewsletter=%s"
                        .formatted(payload.getTechnicalNewsletterSubscribed()));
    }

    @Test
    void saveEventFailsFastWhenOutboxRepositoryFails() {
        OutboxService outboxService = new OutboxService(userRepository, outboxRepository);
        AppUser user = buildUser("broken@example.com");
        when(outboxRepository.save(any(OutboxEvent.class))).thenThrow(new IllegalStateException("db down"));

        IllegalStateException ex = assertThrows(
                IllegalStateException.class,
                () -> outboxService.saveEvent(OutboxAggregateType.USER, user.getId().toString(), OutboxEventType.CREATED, user, null)
        );

        assertTrue(
                ex.getMessage().contains("Не удалось сохранить outbox-событие"),
                "expected.message.contains='Не удалось сохранить outbox-событие' actual.message='%s'".formatted(ex.getMessage())
        );
    }

    @Test
    void saveEventRejectsUpdateWithoutBeforeSnapshot() {
        OutboxService outboxService = new OutboxService(userRepository, outboxRepository);
        AppUser user = buildUser("updated@example.com");

        IllegalStateException ex = assertThrows(
                IllegalStateException.class,
                () -> outboxService.saveEvent(OutboxAggregateType.USER, user.getId().toString(), OutboxEventType.UPDATED, user, null)
        );

        assertEquals("UPDATE outbox-событие должно содержать payloadBefore", ex.getMessage(),
                "expected.message='UPDATE outbox-событие должно содержать payloadBefore' actual.message='%s'".formatted(ex.getMessage()));
        verify(outboxRepository, never()).save(any());
    }

    @Test
    void saveEventRejectsDeleteWithPayloadAfter() {
        OutboxService outboxService = new OutboxService(userRepository, outboxRepository);
        AppUser user = buildUser("deleted@example.com");

        IllegalStateException ex = assertThrows(
                IllegalStateException.class,
                () -> outboxService.saveEvent(OutboxAggregateType.USER, user.getId().toString(), OutboxEventType.DELETED, user, user)
        );

        assertEquals("DELETE outbox-событие не должно содержать payloadAfter", ex.getMessage(),
                "expected.message='DELETE outbox-событие не должно содержать payloadAfter' actual.message='%s'".formatted(ex.getMessage()));
        verify(outboxRepository, never()).save(any());
    }

    @Test
    void rollbackAggregateUpdatesManagedUserInsteadOfSavingDetachedSnapshot() {
        OutboxService outboxService = new OutboxService(userRepository, outboxRepository);
        AppUser persistentUser = buildUser("actual@example.com");
        persistentUser.setName("Actual");
        persistentUser.setSafeMode(false);

        User snapshot = User.newBuilder()
                .setId(persistentUser.getId().toString())
                .setName("Before Update")
                .setAvatarUrl("/avatars/before.png")
                .setEmail("before@example.com")
                .setEnabled(true)
                .setLocked(false)
                .setEndedGame(false)
                .setSafeMode(true)
                .setTechnicalNewsletterSubscribed(true)
                .putAllRoles(Map.of("roles", "ADMIN"))
                .build();

        OutboxEvent event = OutboxEvent.builder()
                .id(88L)
                .aggregateType(OutboxAggregateType.USER)
                .aggregateId(persistentUser.getId().toString())
                .type(OutboxEventType.UPDATED)
                .status(OutboxStatus.FAILED)
                .retries(1)
                .payloadBeforeBase64(java.util.Base64.getEncoder().encodeToString(snapshot.toByteArray()))
                .build();

        when(userRepository.findById(persistentUser.getId())).thenReturn(Optional.of(persistentUser));

        outboxService.rollbackAggregate(event);

        verify(userRepository).save(persistentUser);
        assertEquals("Before Update", persistentUser.getName(),
                "expected.userName='Before Update' actual.userName='%s'".formatted(persistentUser.getName()));
        assertEquals("before@example.com", persistentUser.getWho().getEmail(),
                "expected.userEmail='before@example.com' actual.userEmail='%s'".formatted(persistentUser.getWho().getEmail()));
        assertEquals("ADMIN", String.valueOf(persistentUser.getRoles().getAppUserRole().get("roles")),
                "expected.role='ADMIN' actual.roles=%s".formatted(persistentUser.getRoles().getAppUserRole()));
        assertTrue(persistentUser.isSafeMode(), "expected.safeMode=true actual.safeMode=false");
        assertTrue(persistentUser.isTechnicalNewsletterSubscribed(),
                "expected.technicalNewsletterSubscribed=true actual=false");
    }

    private static AppUser buildUser(String email) {
        AppUser user = new AppUser();
        user.setId(UUID.randomUUID());
        user.setName("Original");
        user.setAvatarUrl("/avatars/original.png");
        user.setEnable(true);
        user.setLocked(false);
        user.setEndedGame(false);
        user.setSafeMode(false);
        user.setMarketingNewsletterSubscribed(false);
        user.setTechnicalNewsletterSubscribed(true);

        Who who = new Who();
        who.setEmail(email);
        user.setWho(who);

        Roles roles = new Roles();
        roles.setAppUserRole(Map.of("roles", "USER"));
        user.setRoles(roles);
        return user;
    }
}
