package com.flexikanban.userservice.service;

import com.flexikanban.userservice.email.EmailServiceClient;
import com.flexikanban.userservice.model.AppUser;
import com.flexikanban.userservice.model.Who;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class TechnicalEmailNotificationServiceTest {

    @Mock
    private EmailServiceClient emailServiceClient;

    @Mock
    private Clock clock;

    @Test
    void notifySuccessfulLoginIfEnabledSendsTechnicalEmail() {
        Instant loginInstant = Instant.parse("2026-04-01T10:14:00Z");
        TechnicalEmailNotificationService service = new TechnicalEmailNotificationService(emailServiceClient, clock);
        AppUser user = buildUser("notify@example.com", true);

        org.mockito.Mockito.when(clock.instant()).thenReturn(loginInstant);

        service.notifySuccessfulLoginIfEnabled(
                user,
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/146.0.0.0 Safari/537.36"
        );

        verify(emailServiceClient).sendEmail(
                eq("notify@example.com"),
                eq("Новый вход в аккаунт FlexiKanban"),
                contains("Chrome on Windows")
        );
    }

    @Test
    void notifySuccessfulLoginIfEnabledSkipsWhenTechnicalNewsletterDisabled() {
        TechnicalEmailNotificationService service = new TechnicalEmailNotificationService(emailServiceClient, clock);
        AppUser user = buildUser("notify@example.com", false);

        service.notifySuccessfulLoginIfEnabled(user, "python-requests/2.32.5");

        verify(emailServiceClient, never()).sendEmail(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void notifySuccessfulLoginIfEnabledDoesNotPropagateDeliveryFailures() {
        Instant loginInstant = Instant.parse("2026-04-01T10:14:00Z");
        TechnicalEmailNotificationService service = new TechnicalEmailNotificationService(emailServiceClient, clock);
        AppUser user = buildUser("notify@example.com", true);

        org.mockito.Mockito.when(clock.instant()).thenReturn(loginInstant);
        doThrow(new IllegalStateException("email down"))
                .when(emailServiceClient)
                .sendEmail(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString());

        service.notifySuccessfulLoginIfEnabled(user, "python-requests/2.32.5");

        verify(emailServiceClient).sendEmail(
                eq("notify@example.com"),
                eq("Новый вход в аккаунт FlexiKanban"),
                contains("Это точно были вы?")
        );
    }

    private static AppUser buildUser(String email, boolean technicalNewsletterSubscribed) {
        AppUser user = new AppUser();
        user.setId(UUID.randomUUID());
        user.setName("User");
        user.setSafeMode(false);
        user.setTechnicalNewsletterSubscribed(technicalNewsletterSubscribed);
        user.setUpdatedAt(loginTimestamp());

        Who who = new Who();
        who.setId(user.getId());
        who.setEmail(email);
        who.setAppUser(user);
        user.setWho(who);
        return user;
    }

    private static java.time.LocalDateTime loginTimestamp() {
        return java.time.LocalDateTime.ofInstant(Instant.parse("2026-04-01T10:14:00Z"), ZoneOffset.UTC);
    }
}
