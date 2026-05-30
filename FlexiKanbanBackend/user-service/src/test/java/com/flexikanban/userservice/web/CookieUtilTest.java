package com.flexikanban.userservice.web;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CookieUtilTest {

    @Test
    void addRefreshTokenCookieUsesSslFlagWhenOverrideBlank() {
        CookieUtil util = new CookieUtil("", true, "Strict", "/api/users/auth");
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        util.addRefreshTokenCookie(request, response, "refresh-token-value");

        String header = response.getHeader("Set-Cookie");
        assertTrue(header.contains("refreshToken=refresh-token-value"), "input.token=refresh-token-value expected.cookieValuePresent=true actual.header=%s".formatted(header));
        assertTrue(header.contains("HttpOnly"), "input.cookie expected.httpOnly=true actual.header=%s".formatted(header));
        assertTrue(header.contains("Secure"), "input.secureOverride='' sslEnabled=true expected.secure=true actual.header=%s".formatted(header));
        assertTrue(header.contains("Path=/api/users/auth"), "input.cookie expected.path=/api/users/auth actual.header=%s".formatted(header));
        assertTrue(header.contains("Max-Age=1209600"), "input.cookie expected.maxAge=1209600 actual.header=%s".formatted(header));
        assertTrue(header.contains("SameSite=Strict"), "input.cookie expected.sameSite=Strict actual.header=%s".formatted(header));
    }

    @Test
    void addRefreshTokenCookieUsesOverrideFalseWhenProvided() {
        CookieUtil util = new CookieUtil("false", true, "Strict", "/api/users/auth");
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        util.addRefreshTokenCookie(request, response, "token");

        String header = response.getHeader("Set-Cookie");
        assertFalse(header.contains("Secure"), "input.secureOverride=false sslEnabled=true expected.secure=false actual.header=%s".formatted(header));
    }

    @Test
    void addRefreshTokenCookieUsesOverrideTrueWhenProvided() {
        CookieUtil util = new CookieUtil("true", false, "Strict", "/api/users/auth");
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        util.addRefreshTokenCookie(request, response, "token");

        String header = response.getHeader("Set-Cookie");
        assertTrue(header.contains("Secure"), "input.secureOverride=true sslEnabled=false expected.secure=true actual.header=%s".formatted(header));
    }

    @Test
    void addRefreshTokenCookieUsesForwardedProtoWhenBehindProxy() {
        CookieUtil util = new CookieUtil("", false, "Strict", "/api/users/auth");
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Forwarded-Proto", "https");
        MockHttpServletResponse response = new MockHttpServletResponse();

        util.addRefreshTokenCookie(request, response, "token");

        String header = response.getHeader("Set-Cookie");
        assertTrue(header.contains("Secure"), "input.forwardedProto=https expected.secure=true actual.header=%s".formatted(header));
    }

    @Test
    void addRefreshTokenCookieUsesDomainAndCustomTtlWhenConfigured() {
        CookieUtil util = new CookieUtil("", true, "Strict", "/api/users/auth", "refreshToken", ".example.com", 300000);
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        util.addRefreshTokenCookie(request, response, "token");

        String header = response.getHeader("Set-Cookie");
        assertTrue(header.contains("Domain=example.com"), "input.domain=.example.com expected.domain=example.com actual.header=%s".formatted(header));
        assertTrue(header.contains("Max-Age=300"), "input.ttlMs=300000 expected.maxAge=300 actual.header=%s".formatted(header));
    }

    @Test
    void addRefreshTokenCookieRejectsBlankToken() {
        CookieUtil util = new CookieUtil("", true, "Strict", "/api/users/auth");
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        IllegalArgumentException ex = org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> util.addRefreshTokenCookie(request, response, " "));
        assertEquals("Refresh token cookie не должна создаваться с пустым значением", ex.getMessage(),
                "expected.message='Refresh token cookie не должна создаваться с пустым значением' actual.message='%s'".formatted(ex.getMessage()));
    }

    @Test
    void addRefreshTokenCookieRejectsSameSiteNoneWithoutSecureTransport() {
        CookieUtil util = new CookieUtil("", false, "None", "/api/users/auth");
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        IllegalStateException ex = org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class,
                () -> util.addRefreshTokenCookie(request, response, "token"));
        assertEquals("SameSite=None требует Secure cookie", ex.getMessage(),
                "expected.message='SameSite=None требует Secure cookie' actual.message='%s'".formatted(ex.getMessage()));
    }

    @Test
    void addRefreshTokenCookieAcceptsSameSiteNoneWhenForwardedHeaderShowsHttps() {
        CookieUtil util = new CookieUtil("", false, "None", "/api/users/auth");
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Forwarded", "for=1.2.3.4;proto=https, for=10.0.0.1;proto=http");
        MockHttpServletResponse response = new MockHttpServletResponse();

        util.addRefreshTokenCookie(request, response, "token");

        String header = response.getHeader("Set-Cookie");
        assertTrue(header.contains("Secure"), "input.forwarded=proto=https expected.secure=true actual.header=%s".formatted(header));
        assertTrue(header.contains("SameSite=None"), "input.sameSite=None expected.sameSite=None actual.header=%s".formatted(header));
    }

    @Test
    void getRefreshTokenFromCookieReturnsValueWhenPresent() {
        CookieUtil util = new CookieUtil("", false, "Strict", "/api/users/auth");
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setCookies(new Cookie("other", "1"), new Cookie("refreshToken", "abc123"));

        String token = util.getRefreshTokenFromCookie(request);

        assertEquals("abc123", token, "input.cookies=[other,refreshToken] expected.token=abc123 actual.token=%s".formatted(token));
    }

    @Test
    void getRefreshTokenFromCookieReturnsNullWhenCookiesAbsent() {
        CookieUtil util = new CookieUtil("", false, "Strict", "/api/users/auth");
        MockHttpServletRequest request = new MockHttpServletRequest();

        String token = util.getRefreshTokenFromCookie(request);

        assertNull(token, "input.cookies=null expected.token=null actual.token=%s".formatted(token));
    }

    @Test
    void getRefreshTokenFromCookieReturnsNullWhenCookieMissing() {
        CookieUtil util = new CookieUtil("", false, "Strict", "/api/users/auth");
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setCookies(new Cookie("session", "s1"));

        String token = util.getRefreshTokenFromCookie(request);

        assertNull(token, "input.cookies=[session] expected.token=null actual.token=%s".formatted(token));
    }

    @Test
    void getRefreshTokenFromCookieReturnsNullWhenCookieValueBlank() {
        CookieUtil util = new CookieUtil("", false, "Strict", "/api/users/auth");
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setCookies(new Cookie("refreshToken", " "));

        String token = util.getRefreshTokenFromCookie(request);

        assertNull(token, "input.cookieValue=' ' expected.token=null actual.token=%s".formatted(token));
    }

    @Test
    void getRefreshTokenFromCookiePrefersLastNonBlankDuplicateValue() {
        CookieUtil util = new CookieUtil("", false, "Strict", "/api/users");
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setCookies(
                new Cookie("refreshToken", "legacy-token"),
                new Cookie("refreshToken", "current-token")
        );

        String token = util.getRefreshTokenFromCookie(request);

        assertEquals("current-token", token,
                "input.cookies=[legacy-token,current-token] expected.token=current-token actual.token=%s".formatted(token));
    }

    @Test
    void clearRefreshTokenCookieAddsExpiredCookie() {
        CookieUtil util = new CookieUtil("true", false, "Strict", "/api/users/auth");
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        util.clearRefreshTokenCookie(request, response);

        String header = response.getHeader("Set-Cookie");
        assertTrue(header.contains("Max-Age=0"), "input.clearCookie expected.maxAge=0 actual.header=%s".formatted(header));
        assertTrue(header.contains("HttpOnly"), "input.clearCookie expected.httpOnly=true actual.header=%s".formatted(header));
        assertTrue(header.contains("Secure"), "input.secureOverride=true expected.secure=true actual.header=%s".formatted(header));
        assertTrue(header.contains("Path=/api/users/auth"), "input.clearCookie expected.path=/api/users/auth actual.header=%s".formatted(header));
    }

    @Test
    void addRefreshTokenCookieAlsoExpiresLegacyAuthPathWhenCurrentPathIsUsersRoot() {
        CookieUtil util = new CookieUtil("", true, "Strict", "/api/users");
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        util.addRefreshTokenCookie(request, response, "token");

        List<String> headers = response.getHeaders("Set-Cookie");
        assertEquals(2, headers.size(), "expected.twoSetCookieHeaders=true actual.headers=%s".formatted(headers));
        assertTrue(headers.stream().anyMatch(header -> header.contains("Path=/api/users/auth") && header.contains("Max-Age=0")),
                "expected.legacyCleanupHeader=true actual.headers=%s".formatted(headers));
        assertTrue(headers.stream().anyMatch(header -> header.contains("refreshToken=token") && header.contains("Path=/api/users")),
                "expected.currentRefreshHeader=true actual.headers=%s".formatted(headers));
    }

    @Test
    void clearRefreshTokenCookieAlsoExpiresLegacyAuthPathWhenCurrentPathIsUsersRoot() {
        CookieUtil util = new CookieUtil("", true, "Strict", "/api/users");
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        util.clearRefreshTokenCookie(request, response);

        List<String> headers = response.getHeaders("Set-Cookie");
        assertEquals(2, headers.size(), "expected.twoSetCookieHeaders=true actual.headers=%s".formatted(headers));
        assertTrue(headers.stream().anyMatch(header -> header.contains("Path=/api/users/auth") && header.contains("Max-Age=0")),
                "expected.legacyCleanupHeader=true actual.headers=%s".formatted(headers));
        assertTrue(headers.stream().anyMatch(header -> header.contains("Path=/api/users") && header.contains("Max-Age=0")),
                "expected.currentCleanupHeader=true actual.headers=%s".formatted(headers));
    }

    @Test
    void constructorRejectsInvalidSecureOverride() {
        IllegalArgumentException ex = org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> new CookieUtil("not-bool", false, "Strict", "/api/users/auth"));
        assertEquals("app.cookies.secure должен быть true, false или пустым", ex.getMessage(),
                "expected.message='app.cookies.secure должен быть true, false или пустым' actual.message='%s'".formatted(ex.getMessage()));
    }

    @Test
    void constructorRejectsInvalidSameSite() {
        IllegalArgumentException ex = org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> new CookieUtil("", false, "Invalid", "/api/users/auth"));
        assertEquals("app.cookies.same-site должен быть Strict, Lax или None", ex.getMessage(),
                "expected.message='app.cookies.same-site должен быть Strict, Lax или None' actual.message='%s'".formatted(ex.getMessage()));
    }

    @Test
    void constructorRejectsExplicitInsecureSameSiteNone() {
        IllegalArgumentException ex = org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> new CookieUtil("false", false, "None", "/api/users/auth"));
        assertEquals("SameSite=None требует Secure cookie", ex.getMessage(),
                "expected.message='SameSite=None требует Secure cookie' actual.message='%s'".formatted(ex.getMessage()));
    }
}
