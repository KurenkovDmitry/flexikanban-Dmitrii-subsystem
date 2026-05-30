package com.flexikanban.userservice.config;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.BeanCreationException;
import org.springframework.boot.test.util.TestPropertyValues;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PasswordConfigTest {

    /**
     * Снижаем cost factor в тестах, чтобы проверки работали быстрее,
     * но всё ещё оставались в допустимом диапазоне конфигурации.
     */
    private static final int TEST_BCRYPT_STRENGTH = 10;

    /**
     * Базовое тестовое значение для проверки пользовательского пароля/секрета.
     */
    private static final String RAW_SECRET = "salt-valuePassword1";

    /**
     * Текущий активный pepper в сценарии тестовой ротации.
     */
    private static final String ACTIVE_PEPPER = "pepper-v2";

    /**
     * Старый pepper, который должен оставаться читаемым после ротации.
     */
    private static final String LEGACY_PEPPER = "pepper-v1";

    @Test
    void passwordEncoderWithoutPepperKeepsLegacyBcryptContract() {
        try (PasswordEncoderContext context = startContext(
                "security.password.strength=" + TEST_BCRYPT_STRENGTH
        )) {
            PasswordEncoder encoder = context.encoder();

            String encodedSecret = encoder.encode(RAW_SECRET);

            assertTrue(encoder.matches(RAW_SECRET, encodedSecret),
                    "expected.encoderMatchesLegacySecret=true actual.encoderMatchesLegacySecret=false");
        }
    }

    @Test
    void passwordEncoderWithPepperSupportsLegacyHashesAndPeppersNewOnes() {
        BCryptPasswordEncoder legacyBcrypt = new BCryptPasswordEncoder(TEST_BCRYPT_STRENGTH);
        String legacyHashWithoutPepper = legacyBcrypt.encode(RAW_SECRET);

        try (PasswordEncoderContext context = startContext(
                "security.password.strength=" + TEST_BCRYPT_STRENGTH,
                "security.password.pepper.current=" + ACTIVE_PEPPER
        )) {
            PasswordEncoder encoder = context.encoder();

            // Старый hash без pepper обязан по-прежнему проходить,
            // иначе rollout сломает логин всех существующих пользователей.
            assertTrue(encoder.matches(RAW_SECRET, legacyHashWithoutPepper),
                    "expected.legacyHashStillMatches=true actual.legacyHashStillMatches=false");

            String newPepperedHash = encoder.encode(RAW_SECRET);

            // Новый hash должен успешно проходить через pepper-aware encoder.
            assertTrue(encoder.matches(RAW_SECRET, newPepperedHash),
                    "expected.newPepperedHashMatches=true actual.newPepperedHashMatches=false");

            // И одновременно не должен совпадать с plain BCrypt по сырому raw secret,
            // иначе фактического применения pepper не произошло.
            assertFalse(legacyBcrypt.matches(RAW_SECRET, newPepperedHash),
                    "expected.plainBcryptMatchesPepperedHash=false actual.plainBcryptMatchesPepperedHash=true");
        }
    }

    @Test
    void passwordEncoderAcceptsLegacyPepperDuringRotation() {
        BCryptPasswordEncoder bcrypt = new BCryptPasswordEncoder(TEST_BCRYPT_STRENGTH);
        String hashWithLegacyPepper = bcrypt.encode(LEGACY_PEPPER + RAW_SECRET);

        try (PasswordEncoderContext context = startContext(
                "security.password.strength=" + TEST_BCRYPT_STRENGTH,
                "security.password.pepper.current=" + ACTIVE_PEPPER,
                "security.password.pepper.accepted=" + LEGACY_PEPPER
        )) {
            PasswordEncoder encoder = context.encoder();

            assertTrue(encoder.matches(RAW_SECRET, hashWithLegacyPepper),
                    "expected.legacyPepperHashMatches=true actual.legacyPepperHashMatches=false");
        }
    }

    @Test
    void passwordEncoderRejectsAcceptedPepperListWithoutActivePepper() {
        BeanCreationException beanCreationException = assertThrows(
                BeanCreationException.class,
                () -> startContext(
                        "security.password.strength=" + TEST_BCRYPT_STRENGTH,
                        "security.password.pepper.accepted=" + LEGACY_PEPPER
                ),
                "expected.beanCreationException=true actual.beanCreationException=false"
        );

        Throwable rootCause = rootCause(beanCreationException);
        assertTrue(rootCause instanceof IllegalStateException,
                "expected.rootCauseType=IllegalStateException actual.rootCauseType=%s"
                        .formatted(rootCause == null ? "null" : rootCause.getClass().getSimpleName()));
        assertEquals(
                "security.password.pepper.accepted нельзя задавать без security.password.pepper.current",
                rootCause.getMessage(),
                "expected.rootCauseMessage matches validation message"
        );
    }

    /**
     * Поднимает минимальный Spring-контекст только для `PasswordConfig`.
     *
     * @param properties тестовые property override
     * @return обёртка над контекстом и `PasswordEncoder`
     */
    private PasswordEncoderContext startContext(String... properties) {
        AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
        try {
            TestPropertyValues.of(properties).applyTo(context);
            context.register(PasswordConfig.class);
            context.refresh();
            return new PasswordEncoderContext(context);
        } catch (RuntimeException ex) {
            context.close();
            throw ex;
        }
    }

    /**
     * Разворачивает цепочку причин исключения до корневой.
     *
     * @param throwable исходное исключение
     * @return самая глубокая причина или исходное исключение, если цепочки нет
     */
    private Throwable rootCause(Throwable throwable) {
        Throwable current = throwable;
        while (current.getCause() != null) {
            current = current.getCause();
        }
        return current;
    }

    /**
     * Маленькая обёртка над Spring-контекстом, чтобы тесты были чище.
     */
    private record PasswordEncoderContext(AnnotationConfigApplicationContext context) implements AutoCloseable {

        /**
         * Достаёт `PasswordEncoder` из поднятого тестового контекста.
         *
         * @return bean encoder-а
         */
        private PasswordEncoder encoder() {
            return context.getBean(PasswordEncoder.class);
        }

        @Override
        public void close() {
            context.close();
        }
    }
}
