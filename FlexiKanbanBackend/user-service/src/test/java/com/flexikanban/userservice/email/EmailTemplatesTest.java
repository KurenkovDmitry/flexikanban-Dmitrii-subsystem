package com.flexikanban.userservice.email;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EmailTemplatesTest {

    @Test
    void registrationConfirmationEscapesDynamicHtmlAndPreservesSafeHttpLink() {
        String html = EmailTemplates.registrationConfirmation(
                "<b>Иван</b>",
                "https://example.com/confirm?token=a&next=b"
        );

        assertTrue(html.contains("&lt;b&gt;Иван&lt;/b&gt;"), "input.username=<b>Иван</b> expected.escapedUsernamePresent=true actual.html=%s".formatted(html));
        assertFalse(html.contains("<b>Иван</b>"), "input.username=<b>Иван</b> expected.rawUsernameAbsent=true actual.html=%s".formatted(html));
        assertTrue(
                html.contains("href=\"https://example.com/confirm?token=a&amp;next=b\""),
                "input.link=https://example.com/confirm?token=a&next=b expected.escapedHrefPresent=true actual.html=%s".formatted(html)
        );
        assertTrue(
                html.contains(">https://example.com/confirm?token=a&amp;next=b<"),
                "input.link=https://example.com/confirm?token=a&next=b expected.escapedVisibleLinkPresent=true actual.html=%s".formatted(html)
        );
    }

    @Test
    void registrationConfirmationRejectsNonHttpLinks() {
        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> EmailTemplates.registrationConfirmation("Иван", "javascript:alert(1)")
        );

        assertEquals(
                "Ссылка подтверждения должна использовать http или https",
                ex.getMessage(),
                "input.link=javascript:alert(1) expected.message='Ссылка подтверждения должна использовать http или https' actual.message='%s'".formatted(ex.getMessage())
        );
    }

    @Test
    void passwordResetEscapesDynamicHtml() {
        String html = EmailTemplates.passwordReset(
                "<script>alert(1)</script>",
                "<b>Temp123</b>"
        );

        assertTrue(
                html.contains("&lt;script&gt;alert(1)&lt;/script&gt;"),
                "input.username=<script>alert(1)</script> expected.escapedUsernamePresent=true actual.html=%s".formatted(html)
        );
        assertFalse(
                html.contains("<script>alert(1)</script>"),
                "input.username=<script>alert(1)</script> expected.rawUsernameAbsent=true actual.html=%s".formatted(html)
        );
        assertTrue(
                html.contains("&lt;b&gt;Temp123&lt;/b&gt;"),
                "input.password=<b>Temp123</b> expected.escapedPasswordPresent=true actual.html=%s".formatted(html)
        );
        assertFalse(
                html.contains("<b>Temp123</b>"),
                "input.password=<b>Temp123</b> expected.rawPasswordAbsent=true actual.html=%s".formatted(html)
        );
    }

    @Test
    void successfulLoginVerificationEscapesDynamicHtml() {
        String html = EmailTemplates.successfulLoginVerification(
                "<b>Иван</b>",
                "<script>Chrome on Windows</script>",
                "<i>01.04.2026 13:14 UTC</i>"
        );

        assertTrue(html.contains("&lt;b&gt;Иван&lt;/b&gt;"),
                "expected.escapedUsernamePresent=true actual.html=%s".formatted(html));
        assertTrue(html.contains("&lt;script&gt;Chrome on Windows&lt;/script&gt;"),
                "expected.escapedClientPresent=true actual.html=%s".formatted(html));
        assertTrue(html.contains("&lt;i&gt;01.04.2026 13:14 UTC&lt;/i&gt;"),
                "expected.escapedOccurredAtPresent=true actual.html=%s".formatted(html));
        assertFalse(html.contains("<script>Chrome on Windows</script>"),
                "expected.rawClientAbsent=true actual.html=%s".formatted(html));
        assertTrue(html.contains("Это точно были вы?"),
                "expected.verificationQuestionPresent=true actual.html=%s".formatted(html));
    }
}
