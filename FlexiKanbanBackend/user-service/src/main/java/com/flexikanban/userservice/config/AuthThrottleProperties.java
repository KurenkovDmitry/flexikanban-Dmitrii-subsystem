package com.flexikanban.userservice.config;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Конфигурационные свойства троттлинга аутентификации.
 *
 * <p>Здесь хранятся три независимые политики защиты:
 * для связки "источник + email",
 * для сценария password spray
 * и для общего burst по источнику.</p>
 *
 * <p>Класс также сам валидирует значения после биндинга,
 * чтобы сервис не стартовал с некорректной security-конфигурацией.</p>
 */
@ConfigurationProperties(prefix = "security.auth-throttle")
public class AuthThrottleProperties implements InitializingBean {

    /**
     * Дефолтный интервал фоновой очистки старых записей троттлинга.
     */
    private static final long DEFAULT_CLEANUP_INTERVAL_MS = 1_800_000L;

    /**
     * Дефолтные значения политики для сценария "источник + email".
     */
    private static final int DEFAULT_LOGIN_PASSWORD_FREE_ATTEMPTS = 3;
    private static final int DEFAULT_LOGIN_PASSWORD_STEP_ATTEMPTS = 2;
    private static final Duration DEFAULT_LOGIN_PASSWORD_BASE_BLOCK = Duration.ofSeconds(30);
    private static final Duration DEFAULT_LOGIN_PASSWORD_MAX_BLOCK = Duration.ofDays(1);
    private static final Duration DEFAULT_LOGIN_PASSWORD_RESET_AFTER = Duration.ofHours(12);

    /**
     * Дефолтные значения политики для password spray.
     */
    private static final int DEFAULT_PASSWORD_SPRAY_FREE_ATTEMPTS = 5;
    private static final int DEFAULT_PASSWORD_SPRAY_STEP_ATTEMPTS = 3;
    private static final Duration DEFAULT_PASSWORD_SPRAY_BASE_BLOCK = Duration.ofMinutes(1);
    private static final Duration DEFAULT_PASSWORD_SPRAY_MAX_BLOCK = Duration.ofMinutes(20);
    private static final Duration DEFAULT_PASSWORD_SPRAY_RESET_AFTER = Duration.ofHours(12);

    /**
     * Дефолтные значения политики для общего burst по источнику.
     */
    private static final int DEFAULT_SOURCE_BURST_FREE_ATTEMPTS = 12;
    private static final int DEFAULT_SOURCE_BURST_STEP_ATTEMPTS = 5;
    private static final Duration DEFAULT_SOURCE_BURST_BASE_BLOCK = Duration.ofSeconds(15);
    private static final Duration DEFAULT_SOURCE_BURST_MAX_BLOCK = Duration.ofMinutes(10);
    private static final Duration DEFAULT_SOURCE_BURST_RESET_AFTER = Duration.ofHours(6);

    /**
     * Интервал фоновой очистки старых записей троттлинга.
     */
    private long cleanupIntervalMs = DEFAULT_CLEANUP_INTERVAL_MS;

    /**
     * Политика для сценария подбора пароля по конкретному аккаунту.
     */
    private final Policy loginPassword = new Policy(
            DEFAULT_LOGIN_PASSWORD_FREE_ATTEMPTS,
            DEFAULT_LOGIN_PASSWORD_STEP_ATTEMPTS,
            DEFAULT_LOGIN_PASSWORD_BASE_BLOCK,
            DEFAULT_LOGIN_PASSWORD_MAX_BLOCK,
            DEFAULT_LOGIN_PASSWORD_RESET_AFTER
    );

    /**
     * Политика для сценария password spray.
     */
    private final Policy passwordSpray = new Policy(
            DEFAULT_PASSWORD_SPRAY_FREE_ATTEMPTS,
            DEFAULT_PASSWORD_SPRAY_STEP_ATTEMPTS,
            DEFAULT_PASSWORD_SPRAY_BASE_BLOCK,
            DEFAULT_PASSWORD_SPRAY_MAX_BLOCK,
            DEFAULT_PASSWORD_SPRAY_RESET_AFTER
    );

    /**
     * Политика для всплеска запросов с одного источника.
     */
    private final Policy sourceBurst = new Policy(
            DEFAULT_SOURCE_BURST_FREE_ATTEMPTS,
            DEFAULT_SOURCE_BURST_STEP_ATTEMPTS,
            DEFAULT_SOURCE_BURST_BASE_BLOCK,
            DEFAULT_SOURCE_BURST_MAX_BLOCK,
            DEFAULT_SOURCE_BURST_RESET_AFTER
    );

    public long getCleanupIntervalMs() {
        return cleanupIntervalMs;
    }

    public void setCleanupIntervalMs(long cleanupIntervalMs) {
        this.cleanupIntervalMs = cleanupIntervalMs;
    }

    public Policy getLoginPassword() {
        return loginPassword;
    }

    public Policy getPasswordSpray() {
        return passwordSpray;
    }

    public Policy getSourceBurst() {
        return sourceBurst;
    }

    /**
     * Валидация конфигурации после того, как Spring завершил биндинг значений.
     *
     * <p>Если здесь найдено некорректное значение,
     * сервис должен упасть на старте, а не работать с ложным чувством безопасности.</p>
     */
    @Override
    public void afterPropertiesSet() {

        // Проверяем интервал фоновой очистки.
        if (cleanupIntervalMs <= 0) {
            throw new IllegalStateException("security.auth-throttle.cleanup-interval-ms должен быть > 0");
        }

        // Проверяем каждую политику отдельно,
        // чтобы ошибка в конфиге сразу указывала на проблемный блок.
        validatePolicy("security.auth-throttle.login-password", loginPassword);
        validatePolicy("security.auth-throttle.password-spray", passwordSpray);
        validatePolicy("security.auth-throttle.source-burst", sourceBurst);
    }

    /**
     * Проверяет одну конкретную throttle-политику.
     *
     * @param path человекочитаемый путь свойства
     * @param policy объект политики
     */
    private void validatePolicy(String path, Policy policy) {
        if (policy == null) {
            throw new IllegalStateException(path + " не должна быть null");
        }
        if (policy.getFreeAttempts() < 0) {
            throw new IllegalStateException(path + ".free-attempts должен быть >= 0");
        }
        if (policy.getStepAttempts() <= 0) {
            throw new IllegalStateException(path + ".step-attempts должен быть > 0");
        }
        validatePositiveDuration(path + ".base-block", policy.getBaseBlock());
        validatePositiveDuration(path + ".max-block", policy.getMaxBlock());
        validatePositiveDuration(path + ".reset-after", policy.getResetAfter());
        if (policy.getMaxBlock().compareTo(policy.getBaseBlock()) < 0) {
            throw new IllegalStateException(path + ".max-block должен быть >= " + path + ".base-block");
        }
    }

    /**
     * Проверяет, что длительность задана и больше нуля.
     */
    private void validatePositiveDuration(String path, Duration value) {
        if (value == null) {
            throw new IllegalStateException(path + " не должна быть null");
        }
        if (value.isZero() || value.isNegative()) {
            throw new IllegalStateException(path + " должна быть > 0");
        }
    }

    /**
     * Вложенный объект одной throttle-политики.
     */
    public static class Policy {

        /**
         * Число попыток без санкции.
         */
        private int freeAttempts;

        /**
         * Через сколько дополнительных попыток усиливать блокировку.
         */
        private int stepAttempts;

        /**
         * Базовая длительность первой блокировки.
         */
        private Duration baseBlock;

        /**
         * Максимально допустимая длительность блокировки.
         */
        private Duration maxBlock;

        /**
         * Период тишины, после которого история попыток считается протухшей.
         */
        private Duration resetAfter;

        /**
         * Пустой конструктор нужен Spring Boot для биндинга конфигурации.
         */
        public Policy() {
        }

        /**
         * Полный конструктор нужен для безопасных дефолтных значений в коде.
         */
        public Policy(int freeAttempts, int stepAttempts, Duration baseBlock, Duration maxBlock, Duration resetAfter) {
            this.freeAttempts = freeAttempts;
            this.stepAttempts = stepAttempts;
            this.baseBlock = baseBlock;
            this.maxBlock = maxBlock;
            this.resetAfter = resetAfter;
        }

        public int getFreeAttempts() {
            return freeAttempts;
        }

        public void setFreeAttempts(int freeAttempts) {
            this.freeAttempts = freeAttempts;
        }

        public int getStepAttempts() {
            return stepAttempts;
        }

        public void setStepAttempts(int stepAttempts) {
            this.stepAttempts = stepAttempts;
        }

        public Duration getBaseBlock() {
            return baseBlock;
        }

        public void setBaseBlock(Duration baseBlock) {
            this.baseBlock = baseBlock;
        }

        public Duration getMaxBlock() {
            return maxBlock;
        }

        public void setMaxBlock(Duration maxBlock) {
            this.maxBlock = maxBlock;
        }

        public Duration getResetAfter() {
            return resetAfter;
        }

        public void setResetAfter(Duration resetAfter) {
            this.resetAfter = resetAfter;
        }
    }
}
