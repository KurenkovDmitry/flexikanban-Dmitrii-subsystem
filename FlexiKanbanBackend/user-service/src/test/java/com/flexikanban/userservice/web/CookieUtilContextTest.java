package com.flexikanban.userservice.web;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.util.TestPropertyValues;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CookieUtilContextTest {

    @Test
    void springContextCreatesCookieUtilBeanViaAutowiredConstructor() {
        // Поднимаем минимальный контекст, чтобы проверить именно Spring wiring,
        // а не ручное создание helper-класса через тестовый конструктор.
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            TestPropertyValues.of(
                    "app.cookies.secure=",
                    "server.ssl.enabled=false",
                    "app.cookies.same-site=Strict",
                    "app.cookies.refresh-token-path=/api/users",
                    "app.cookies.name=refreshToken",
                    "app.cookies.domain=",
                    "app.cookies.refresh-token-max-age-ms=1209600000"
            ).applyTo(context);

            context.registerBean(CookieUtil.class);
            context.refresh();

            CookieUtil bean = context.getBean(CookieUtil.class);
            assertNotNull(bean, "expected CookieUtil bean to be created by Spring context");
        }
    }

    @Test
    void springContextUsesUsersPathByDefaultWhenRefreshCookiePathIsNotConfigured() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            TestPropertyValues.of(
                    "app.cookies.secure=",
                    "server.ssl.enabled=false",
                    "app.cookies.same-site=Strict",
                    "app.cookies.name=refreshToken",
                    "app.cookies.domain=",
                    "app.cookies.refresh-token-max-age-ms=1209600000"
            ).applyTo(context);

            context.registerBean(CookieUtil.class);
            context.refresh();

            CookieUtil bean = context.getBean(CookieUtil.class);
            MockHttpServletRequest request = new MockHttpServletRequest();
            MockHttpServletResponse response = new MockHttpServletResponse();

            bean.addRefreshTokenCookie(request, response, "refresh-token-value");

            assertTrue(response.getHeaders("Set-Cookie").stream().anyMatch(header -> header.contains("Path=/api/users")),
                    "expected current refresh cookie path=/api/users actual.headers=%s".formatted(response.getHeaders("Set-Cookie")));
            assertTrue(response.getHeaders("Set-Cookie").stream().anyMatch(header -> header.contains("Path=/api/users/auth") && header.contains("Max-Age=0")),
                    "expected legacy cleanup cookie path=/api/users/auth actual.headers=%s".formatted(response.getHeaders("Set-Cookie")));
        }
    }
}
