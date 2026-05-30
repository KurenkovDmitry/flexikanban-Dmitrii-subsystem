package com.flexikanban.userservice.service;

import com.flexikanban.userservice.email.EmailServiceClient;
import com.flexikanban.userservice.email.EmailTemplates;
import com.flexikanban.userservice.model.AppUser;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Отправляет технические email-уведомления, связанные с безопасностью аккаунта.
 *
 * <p>Важно:
 * такие уведомления не должны ломать основной бизнес-flow логина,
 * поэтому ошибки доставки здесь логируются, но не пробрасываются наружу.</p>
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class TechnicalEmailNotificationService {

    private static final String LOGIN_ALERT_SUBJECT = "Новый вход в аккаунт FlexiKanban";
    private static final DateTimeFormatter LOGIN_ALERT_TIME_FORMATTER =
            DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm 'UTC'")
                    .withLocale(Locale.forLanguageTag("ru"))
                    .withZone(ZoneOffset.UTC);

    private final EmailServiceClient emailServiceClient;
    private final Clock clock;

    /**
     * Отправляет email о новом входе, только если пользователь включил техрассылку.
     */
    public void notifySuccessfulLoginIfEnabled(AppUser user, String userAgent) {
        if (user == null || !user.isTechnicalNewsletterSubscribed()) {
            return;
        }

        String recipient = resolveRecipient(user);
        if (recipient == null) {
            return;
        }

        String htmlBody = EmailTemplates.successfulLoginVerification(
                user.getName(),
                RefreshTokenService.renderClientLabel(userAgent),
                LOGIN_ALERT_TIME_FORMATTER.format(clock.instant())
        );

        try {
            emailServiceClient.sendEmail(recipient, LOGIN_ALERT_SUBJECT, htmlBody);
        } catch (RuntimeException ex) {
            log.warn(
                    "Technical login notification failed for ownerEmail={}",
                    maskEmail(recipient),
                    ex
            );
        }
    }

    private String resolveRecipient(AppUser user) {
        if (user.getWho() == null || user.getWho().getEmail() == null) {
            log.warn("Technical notification skipped: user email is missing");
            return null;
        }

        String normalizedEmail = user.getWho().getEmail().trim().toLowerCase(Locale.ROOT);
        if (normalizedEmail.isBlank()) {
            log.warn("Technical notification skipped: normalized email is blank");
            return null;
        }
        return normalizedEmail;
    }

    private String maskEmail(String email) {
        if (email == null || email.isBlank()) {
            return "***";
        }

        int atIndex = email.indexOf('@');
        if (atIndex <= 1) {
            return "***";
        }

        return email.charAt(0) + "***" + email.substring(atIndex);
    }
}
