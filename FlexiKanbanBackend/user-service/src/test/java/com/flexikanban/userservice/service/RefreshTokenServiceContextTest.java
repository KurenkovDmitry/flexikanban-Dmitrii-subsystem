package com.flexikanban.userservice.service;

import com.flexikanban.userservice.config.ClockConfig;
import com.flexikanban.userservice.repository.RefreshTokenRepository;
import com.flexikanban.userservice.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.util.TestPropertyValues;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.mock;

class RefreshTokenServiceContextTest {

    @Test
    void springContextCreatesRefreshTokenServiceBeanViaAutowiredConstructor() {
        // Поднимаем минимальный Spring-контекст,
        // чтобы проверить именно container wiring, а не ручное new RefreshTokenService(...).
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            TestPropertyValues.of("jwt.refresh-token.expiration-ms=1209600000").applyTo(context);

            // Репозиторий подменяем мок-объектом:
            // для этого smoke-сценария нам важно только успешное создание bean-а.
            context.registerBean(RefreshTokenRepository.class, () -> mock(RefreshTokenRepository.class));
            context.registerBean(UserRepository.class, () -> mock(UserRepository.class));
            context.register(ClockConfig.class);
            context.registerBean(RefreshTokenService.class);

            context.refresh();

            RefreshTokenService bean = context.getBean(RefreshTokenService.class);
            assertNotNull(bean, "expected RefreshTokenService bean to be created by Spring context");
        }
    }
}
