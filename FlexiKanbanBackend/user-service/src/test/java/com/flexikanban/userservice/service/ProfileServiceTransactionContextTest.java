package com.flexikanban.userservice.service;

import com.flexikanban.userservice.dto.UpdateUserRequest;
import com.flexikanban.userservice.model.AppUser;
import com.flexikanban.userservice.model.Who;
import com.flexikanban.userservice.outbox.OutboxService;
import com.flexikanban.userservice.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.aop.support.AopUtils;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Проверяет именно Spring proxy-поведение для публичной точки входа обновления профиля.
 *
 * <p>Этот тест нужен как регрессия на реальный баг:
 * controller вызывал {@code updateUser(request)},
 * а outbox внутри требовал уже существующую транзакцию.</p>
 */
class ProfileServiceTransactionContextTest {

    /**
     * Проверяет, что при вызове публичного метода обновления профиля
     * транзакция уже активна к моменту записи в outbox.
     */
    @Test
    void publicUpdateEntryPointStartsTransactionBeforeOutboxWrite() {
        // Поднимаем минимальный Spring-контекст,
        // чтобы проверить реальное поведение proxy, а не ручной new ProfileService(...).
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            // Подготавливаем моки зависимостей, которыми будет пользоваться service.
            UserRepository userRepository = mock(UserRepository.class);
            PasswordService passwordService = mock(PasswordService.class);
            OutboxService outboxService = mock(OutboxService.class);
            AvatarStorageService avatarStorageService = mock(AvatarStorageService.class);
            RefreshTokenService refreshTokenService = mock(RefreshTokenService.class);

            // Фиксируем время, чтобы тест не зависел от системных часов.
            Clock clock = Clock.fixed(Instant.parse("2026-03-31T00:00:00Z"), ZoneOffset.UTC);

            // Регистрируем инфраструктуру транзакций и все необходимые bean-объекты.
            context.register(TransactionTestConfig.class);
            context.registerBean(UserRepository.class, () -> userRepository);
            context.registerBean(PasswordService.class, () -> passwordService);
            context.registerBean(OutboxService.class, () -> outboxService);
            context.registerBean(AvatarStorageService.class, () -> avatarStorageService);
            context.registerBean(RefreshTokenService.class, () -> refreshTokenService);
            context.registerBean(Clock.class, () -> clock);
            context.registerBean(ProfileService.class);
            context.refresh();

            // Получаем service уже из Spring-контекста, чтобы он был обернут proxy.
            ProfileService profileService = context.getBean(ProfileService.class);
            assertTrue(AopUtils.isAopProxy(profileService), "expected ProfileService to be wrapped by Spring transaction proxy");

            // Подготавливаем пользователя и аутентификацию так же, как это делает реальный web-flow.
            String email = "transaction-profile@example.com";
            AppUser user = buildUser(email);
            UpdateUserRequest request = new UpdateUserRequest();
            request.setName("Updated Through Proxy");

            try {
                setAuthentication(email);
                when(userRepository.findByWho_Email(email)).thenReturn(Optional.of(user));
                when(userRepository.save(any(AppUser.class))).thenAnswer(invocation -> invocation.getArgument(0));

                // В точке записи outbox фиксируем главное условие регрессии:
                // Spring-транзакция должна уже быть активна.
                doAnswer(invocation -> {
                    assertTrue(
                            TransactionSynchronizationManager.isActualTransactionActive(),
                            "expected active transaction before outbox saveEvent invocation"
                    );
                    return null;
                }).when(outboxService).saveEvent(any(), anyString(), any(), any(), any());

                profileService.updateUser(request);

                verify(outboxService).saveEvent(any(), anyString(), any(), any(), any());
            } finally {
                SecurityContextHolder.clearContext();
            }
        }
    }

    /**
     * Подкладывает в SecurityContext email текущего пользователя,
     * чтобы сервис смог найти его так же, как в обычном запросе.
     */
    private static void setAuthentication(String email) {
        SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken(email, null));
    }

    /**
     * Собирает минимальную сущность пользователя,
     * которой достаточно для сценария обновления профиля.
     */
    private static AppUser buildUser(String email) {
        // Создаем основную сущность пользователя.
        AppUser user = new AppUser();
        user.setId(UUID.fromString("00000000-0000-0000-0000-000000000123"));
        user.setName("Original Name");
        user.setEnable(true);
        user.setLocked(false);
        user.setEndedGame(false);
        user.setSafeMode(false);
        user.setMarketingNewsletterSubscribed(false);

        // Привязываем вложенный блок с email,
        // потому что именно по нему сервис ищет текущего пользователя.
        Who who = new Who();
        who.setId(user.getId());
        who.setEmail(email);
        who.setAppUser(user);
        user.setWho(who);
        return user;
    }

    /**
     * Включает proxy-based управление транзакциями и отдает тестовый transactionManager.
     */
    @Configuration
    @EnableTransactionManagement(proxyTargetClass = true)
    static class TransactionTestConfig {

        /**
         * Создает transactionManager с именем, которое ожидает production-аннотация.
         */
        @Bean(name = "transactionManager")
        PlatformTransactionManager transactionManager() {
            return new TestTransactionManager();
        }
    }

    /**
     * Дает Spring минимальную транзакционную инфраструктуру без реальной БД.
     *
     * <p>Для этого теста важно не хранение данных,
     * а сам факт активной транзакции внутри proxy-вызова.</p>
     */
    static class TestTransactionManager extends AbstractPlatformTransactionManager {

        /**
         * Хранит признак активной транзакции в рамках текущего потока.
         *
         * <p>Это позволяет вложенному вызову с propagation MANDATORY
         * увидеть уже начатую внешнюю транзакцию.</p>
         */
        private static final ThreadLocal<Boolean> ACTIVE_TRANSACTION = ThreadLocal.withInitial(() -> false);

        /**
         * Описывает снимок транзакционного состояния на момент входа в interceptor.
         */
        private record TransactionState(boolean active) {
        }

        /**
         * Возвращает фиктивный объект транзакции,
         * которого Spring достаточно для внутреннего учета статуса.
         */
        @Override
        protected Object doGetTransaction() {
            return new TransactionState(Boolean.TRUE.equals(ACTIVE_TRANSACTION.get()));
        }

        /**
         * Говорит Spring, была ли транзакция уже открыта до текущего вызова.
         */
        @Override
        protected boolean isExistingTransaction(Object transaction) {
            return transaction instanceof TransactionState state && state.active();
        }

        /**
         * Начинает фиктивную транзакцию.
         *
         * <p>Реальных ресурсов здесь нет,
         * поэтому нам достаточно самого lifecycle от Spring.</p>
         */
        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {
            // Реальных ресурсов нет, поэтому ничего дополнительно не открываем.
            ACTIVE_TRANSACTION.set(true);
        }

        /**
         * Завершает фиктивную транзакцию коммитом.
         */
        @Override
        protected void doCommit(DefaultTransactionStatus status) {
            // Сохранять нечего: тест проверяет только факт существования транзакции.
        }

        /**
         * Завершает фиктивную транзакцию rollback-ом.
         */
        @Override
        protected void doRollback(DefaultTransactionStatus status) {
            // Откатывать нечего: тест работает без реальной БД.
        }

        /**
         * Очищает thread-local после завершения транзакции,
         * чтобы один тест не протекал в другой.
         */
        @Override
        protected void doCleanupAfterCompletion(Object transaction) {
            ACTIVE_TRANSACTION.remove();
        }
    }
}
