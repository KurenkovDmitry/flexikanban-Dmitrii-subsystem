package com.flexikanban.userservice.service;

import com.flexikanban.userservice.config.AuthThrottleProperties;
import com.flexikanban.userservice.dto.LoginRequest;
import com.flexikanban.userservice.model.AuthThrottleEntry;
import com.flexikanban.userservice.model.AuthThrottleScope;
import com.flexikanban.userservice.repository.AuthThrottleEntryRepository;
import com.flexikanban.userservice.security.AuthThrottledException;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Optional;

/**
 * Сервис троттлинга попыток аутентификации.
 *
 * <p>Основная задача этого сервиса:
 * отслеживать неудачные попытки входа и временно блокировать новые попытки,
 * если срабатывают заданные правила защиты.</p>
 *
 * <p>Сервис реализует несколько независимых "срезов" контроля:
 * <ul>
 *   <li>LOGIN_EMAIL — попытки входа для комбинации "источник + email"</li>
 *   <li>PASSWORD_SOURCE — попытки подбора одного пароля с одного источника</li>
 *   <li>SOURCE — слишком частые попытки с одного источника вне зависимости от email</li>
 * </ul>
 * </p>
 *
 * <p>Типичный жизненный цикл:
 * <ol>
 *   <li>До аутентификации вызывается {@link #assertLoginAllowed(LoginAttemptContext)}</li>
 *   <li>Если вход провален — вызывается {@link #recordFailedLogin(LoginAttemptContext)}</li>
 *   <li>Если вход успешен — вызывается {@link #recordSuccessfulLogin(LoginAttemptContext)}</li>
 *   <li>Периодически старые записи очищаются планировщиком</li>
 * </ol>
 * </p>
 *
 * <p>Важно:
 * ключи email / password / ip здесь не хранятся в открытом виде.
 * Перед сохранением они хешируются SHA-256, что уменьшает риск утечки
 * чувствительных данных из таблицы троттлинга.</p>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AuthThrottleService {

    /**
     * Специальный "subject key" для глобального ограничения по источнику.
     *
     * <p>Используется в сценарии, когда нам не важен конкретный email или пароль,
     * а важен сам факт слишком частых запросов с одного клиента.</p>
     */
    private static final String GLOBAL_SUBJECT_KEY = "global";
    private static final String SOURCE_HASH_PREFIX = "source:";
    private static final String EMAIL_HASH_PREFIX = "email:";
    private static final String PASSWORD_HASH_PREFIX = "password:";
    private static final String UNKNOWN_SOURCE = "unknown";
    private static final String HEADER_X_FORWARDED_FOR = "X-Forwarded-For";
    private static final String HEADER_X_REAL_IP = "X-Real-IP";
    private static final String HEADER_FORWARDED = "Forwarded";
    private static final String FORWARDED_FOR_PREFIX = "for=";

    /**
     * Машинный код ошибки троттлинга.
     *
     * <p>Может использоваться:
     * <ul>
     *   <li>во frontend для распознавания типа ошибки</li>
     *   <li>в API-ответах</li>
     *   <li>в логировании и аналитике</li>
     * </ul>
     * </p>
     */
    private static final String THROTTLE_CODE = "AUTH_RATE_LIMITED";

    /**
     * Жесткий верхний предел блокировки для сценария LOGIN_EMAIL.
     *
     * <p>Даже если конфигурация задаст слишком большой maxBlock,
     * для входа по логину/паролю длительность блокировки не превысит 1 день.</p>
     *
     * <p>Это защита от слишком агрессивной или ошибочной конфигурации.</p>
     */
    private static final Duration MAX_LOGIN_PASSWORD_BLOCK = Duration.ofDays(1);

    /**
     * Репозиторий для чтения, блокировки, сохранения и удаления записей троттлинга.
     */
    private final AuthThrottleEntryRepository authThrottleEntryRepository;

    /**
     * Конфигурационные параметры политики троттлинга.
     *
     * <p>Содержит отдельные политики для:
     * <ul>
     *   <li>loginPassword</li>
     *   <li>passwordSpray</li>
     *   <li>sourceBurst</li>
     * </ul>
     * </p>
     */
    private final AuthThrottleProperties authThrottleProperties;

    /**
     * Источник текущего времени.
     *
     * <p>Использование Clock вместо прямого Instant.now() удобно для тестирования:
     * в unit/integration тестах можно подставлять фиксированное или управляемое время.</p>
     */
    private final Clock clock;

    /**
     * Строит контекст попытки входа, который будет использоваться
     * всеми последующими операциями троттлинга.
     *
     * <p>Что делает:
     * <ol>
     *   <li>нормализует email</li>
     *   <li>безопасно извлекает пароль</li>
     *   <li>определяет источник клиента</li>
     *   <li>хеширует все чувствительные значения</li>
     * </ol>
     * </p>
     *
     * <p>На выходе возвращается компактный объект-контекст, который можно
     * передавать между сервисами без повторного вычисления ключей.</p>
     *
     * @param request HTTP-запрос, из которого извлекается IP клиента
     * @param loginRequest DTO запроса логина, содержащее email и пароль
     * @return контекст попытки логина с уже подготовленными хешированными ключами
     */
    public LoginAttemptContext buildLoginAttempt(HttpServletRequest request, LoginRequest loginRequest) {

        // Нормализуем email: trim + lower case.
        String normalizedEmail = normalizeEmail(loginRequest != null ? loginRequest.getEmail() : null);

        // Безопасно извлекаем пароль. Если loginRequest или пароль null — используем пустую строку.
        String password = loginRequest != null && loginRequest.getPassword() != null ? loginRequest.getPassword() : "";

        // Определяем источник клиента на основе заголовков и remote address.
        String clientIp = resolveClientIp(request);

        // Формируем контекст из ХЕШЕЙ, а не из "сырого" email/password.
        return new LoginAttemptContext(
                hashKey(SOURCE_HASH_PREFIX + clientIp),
                hashKey(EMAIL_HASH_PREFIX + normalizedEmail),
                hashKey(PASSWORD_HASH_PREFIX + password)
        );
    }

    /**
     * Проверяет, разрешена ли новая попытка входа по всем активным политикам.
     *
     * <p>Если хотя бы одна политика считает, что текущий клиент должен быть
     * временно заблокирован, будет выброшено {@link AuthThrottledException}.</p>
     *
     * <p>Проверяются три правила:
     * <ul>
     *   <li>ограничение по "источник + email"</li>
     *   <li>ограничение по "источник + пароль"</li>
     *   <li>ограничение по самому источнику</li>
     * </ul>
     * </p>
     *
     * @param context заранее построенный контекст попытки входа
     */
    @Transactional(transactionManager = "transactionManager")
    public void assertLoginAllowed(LoginAttemptContext context) {

        // Берем текущее время один раз, чтобы все проверки выполнялись консистентно.
        Instant now = clock.instant();

        // Проверка сценария "много неудачных попыток входа для email с конкретного источника".
        assertScopeAllowed(AuthThrottleScope.LOGIN_EMAIL, context.sourceKey(), context.emailKey(), authThrottleProperties.getLoginPassword(), now);

        // Проверка сценария password spray / повторное использование одного пароля с одного источника.
        assertScopeAllowed(AuthThrottleScope.PASSWORD_SOURCE, context.sourceKey(), context.passwordKey(), authThrottleProperties.getPasswordSpray(), now);

        // Проверка общего burst-лимита на источник.
        assertScopeAllowed(AuthThrottleScope.SOURCE, context.sourceKey(), GLOBAL_SUBJECT_KEY, authThrottleProperties.getSourceBurst(), now);
    }

    /**
     * Записывает факт неудачной попытки входа по всем политикам.
     *
     * <p>Метод выполняется в новой транзакции {@code REQUIRES_NEW},
     * чтобы запись о провале не откатывалась вместе с основной бизнес-операцией,
     * если выше по стеку произойдет исключение.</p>
     *
     * @param context контекст текущей попытки входа
     */
    @Transactional(transactionManager = "transactionManager", propagation = Propagation.REQUIRES_NEW)
    public void recordFailedLogin(LoginAttemptContext context) {

        // Фиксируем текущее время один раз.
        Instant now = clock.instant();

        // Обновляем статистику по сценарию "источник + email".
        applyFailure(AuthThrottleScope.LOGIN_EMAIL, context.sourceKey(), context.emailKey(), authThrottleProperties.getLoginPassword(), now);

        // Обновляем статистику по сценарию "источник + пароль".
        applyFailure(AuthThrottleScope.PASSWORD_SOURCE, context.sourceKey(), context.passwordKey(), authThrottleProperties.getPasswordSpray(), now);

        // Обновляем статистику по сценарию "источник".
        applyFailure(AuthThrottleScope.SOURCE, context.sourceKey(), GLOBAL_SUBJECT_KEY, authThrottleProperties.getSourceBurst(), now);
    }

    /**
     * Записывает факт успешного входа.
     *
     * <p>Текущая логика очищает только запись для сценария LOGIN_EMAIL.
     * Это означает:
     * <ul>
     *   <li>успешный вход "снимает" накопленную историю неудач для конкретного email с этого источника</li>
     *   <li>но не очищает метрики SOURCE и PASSWORD_SOURCE</li>
     * </ul>
     * </p>
     *
     * <p>Такое поведение - осознанное:
     * даже если один вход удался, это не означает, что нужно забыть возможную
     * вредоносную активность по источнику или подозрительный password spray.</p>
     *
     * @param context контекст текущей попытки входа
     */
    @Transactional(transactionManager = "transactionManager", propagation = Propagation.REQUIRES_NEW)
    public void recordSuccessfulLogin(LoginAttemptContext context) {

        // При успешном входе удаляем только накопленную запись для "source + email".
        authThrottleEntryRepository.deleteByScopeAndSourceKeyAndSubjectKey(
                AuthThrottleScope.LOGIN_EMAIL,
                context.sourceKey(),
                context.emailKey()
        );
    }

    /**
     * Периодическая очистка устаревших записей троттлинга.
     *
     * <p>Запускается по расписанию с фиксированной задержкой между завершениями вызовов.
     * Интервал задается через конфигурацию, а если она не указана —
     * используется значение по умолчанию 1800000 мс (30 минут).</p>
     *
     * <p>Очистка нужна, чтобы:
     * <ul>
     *   <li>не разрасталась таблица</li>
     *   <li>не хранились уже неактуальные блокировки</li>
     *   <li>не копились старые счетчики попыток</li>
     * </ul>
     * </p>
     */
    @Scheduled(fixedDelayString = "${security.auth-throttle.cleanup-interval-ms:1800000}")
    @Transactional(transactionManager = "transactionManager", propagation = Propagation.REQUIRES_NEW)
    public void cleanupExpiredEntries() {

        // Удаляем все записи, срок жизни которых уже истек.
        authThrottleEntryRepository.deleteByExpiresAtBefore(clock.instant());
    }

    /**
     * Проверяет, разрешен ли доступ по конкретной политике/срезу.
     *
     * <p>Логика:
     * <ol>
     *   <li>читаем запись троттлинга с блокировкой строки</li>
     *   <li>если записи нет — доступ разрешен</li>
     *   <li>если запись устарела — удаляем и разрешаем доступ</li>
     *   <li>если активна блокировка blockedUntil > now — выбрасываем исключение</li>
     * </ol>
     * </p>
     *
     * @param scope область троттлинга
     * @param sourceKey хеш источника
     * @param subjectKey хеш subject'а (email/password/global)
     * @param policy политика расчета лимитов
     * @param now текущее время
     */
    private void assertScopeAllowed(AuthThrottleScope scope,
                                    String sourceKey,
                                    String subjectKey,
                                    AuthThrottleProperties.Policy policy,
                                    Instant now) {

        // Ищем запись и сразу берем ее "под обновление", чтобы избежать гонок.
        Optional<AuthThrottleEntry> optionalEntry = authThrottleEntryRepository.findForUpdate(scope, sourceKey, subjectKey);

        // Если записи нет — ограничений по этому ключу сейчас нет.
        if (optionalEntry.isEmpty()) {
            return;
        }

        AuthThrottleEntry entry = optionalEntry.get();

        // Если запись устарела, удаляем ее и считаем, что ограничение больше не действует.
        if (isExpired(entry, now, policy)) {
            authThrottleEntryRepository.delete(entry);
            return;
        }

        // Если blockedUntil установлен и находится в будущем —
        // пользователь/источник сейчас под блокировкой.
        if (entry.getBlockedUntil() != null && entry.getBlockedUntil().isAfter(now)) {

            // Возвращаем минимум 1 секунду, чтобы не отдавать 0 при округлении вниз.
            long retryAfterSeconds = Math.max(1L, Duration.between(now, entry.getBlockedUntil()).toSeconds());

            log.warn(
                    "Authentication throttled: scope={}, retryAfterSeconds={}, attempts={}",
                    scope,
                    retryAfterSeconds,
                    entry.getAttemptCount()
            );

            throw new AuthThrottledException(
                    "Слишком много попыток входа. Повторите позже",
                    THROTTLE_CODE,
                    retryAfterSeconds
            );
        }
    }

    /**
     * Применяет факт провала входа к заданной политике.
     *
     * <p>Здесь есть повторная попытка сохранения при
     * {@link DataIntegrityViolationException}.</p>
     *
     * @param scope область троттлинга
     * @param sourceKey хеш источника
     * @param subjectKey хеш subject'а
     * @param policy политика расчета лимитов
     * @param now текущее время
     */
    private void applyFailure(AuthThrottleScope scope,
                              String sourceKey,
                              String subjectKey,
                              AuthThrottleProperties.Policy policy,
                              Instant now) {
        try {

            // Первая попытка сохранения/обновления записи.
            saveFailedAttempt(scope, sourceKey, subjectKey, policy, now);
        } catch (DataIntegrityViolationException ex) {

            // Если столкнулись с гонкой при вставке уникальной записи,
            // просто повторяем операцию: на второй раз запись уже должна существовать.
            log.debug("Auth throttle entry insert race detected: scope={}", scope, ex);
            saveFailedAttempt(scope, sourceKey, subjectKey, policy, now);
        }
    }

    /**
     * Создает или обновляет запись о неудачной попытке входа.
     *
     * <p>Что делает:
     * <ol>
     *   <li>читает существующую запись или создает новую</li>
     *   <li>при необходимости сбрасывает протухшее состояние</li>
     *   <li>увеличивает счетчик попыток</li>
     *   <li>пересчитывает blockedUntil</li>
     *   <li>пересчитывает expiresAt</li>
     *   <li>сохраняет запись</li>
     * </ol>
     * </p>
     *
     * @param scope область троттлинга
     * @param sourceKey хеш источника
     * @param subjectKey хеш subject'а
     * @param policy политика расчета лимитов
     * @param now текущее время
     */
    private void saveFailedAttempt(AuthThrottleScope scope,
                                   String sourceKey,
                                   String subjectKey,
                                   AuthThrottleProperties.Policy policy,
                                   Instant now) {

        // Ищем строку с блокировкой; если ее нет — создаем новую сущность в памяти.
        AuthThrottleEntry entry = authThrottleEntryRepository.findForUpdate(scope, sourceKey, subjectKey)
                .orElseGet(() -> newEntry(scope, sourceKey, subjectKey));

        // Если старая запись уже считается неактуальной, обнуляем ее перед повторным использованием.
        if (isExpired(entry, now, policy)) {
            resetEntry(entry);
        }

        // Если это первая неудачная попытка в текущем цикле — фиксируем старт окна.
        if (entry.getAttemptCount() == 0) {
            entry.setFirstFailureAt(now);
        }

        // Увеличиваем счетчик неудачных попыток.
        int attempts = entry.getAttemptCount() + 1;
        entry.setAttemptCount(attempts);

        // Обновляем время последнего провала.
        entry.setLastFailureAt(now);

        // Вычисляем длительность блокировки в зависимости от числа попыток и политики.
        Duration blockDuration = calculateBlockDuration(scope, attempts, policy);

        // Если блокировка еще не нужна — blockedUntil = null.
        // Иначе записываем точный момент окончания блокировки.
        entry.setBlockedUntil(blockDuration == null ? null : now.plus(blockDuration));

        // По умолчанию запись живет до now + resetAfter.
        Instant expiresAt = now.plus(policy.getResetAfter());

        // Но если блокировка длиннее, чем resetAfter, запись должна жить хотя бы до конца блокировки.
        if (entry.getBlockedUntil() != null && entry.getBlockedUntil().isAfter(expiresAt)) {
            expiresAt = entry.getBlockedUntil();
        }

        // Сохраняем момент "естественного истечения" записи.
        entry.setExpiresAt(expiresAt);

        // Сохраняем сущность.
        authThrottleEntryRepository.save(entry);
    }

    /**
     * Создает новую запись троттлинга с уже заполненными ключами
     * и базово сброшенным состоянием счетчиков.
     *
     * @param scope область троттлинга
     * @param sourceKey хеш источника
     * @param subjectKey хеш subject'а
     * @return новая сущность AuthThrottleEntry
     */
    private AuthThrottleEntry newEntry(AuthThrottleScope scope, String sourceKey, String subjectKey) {

        // Создаем пустую сущность.
        AuthThrottleEntry entry = new AuthThrottleEntry();

        // Заполняем ключевые атрибуты идентификации записи.
        entry.setScope(scope);
        entry.setSourceKey(sourceKey);
        entry.setSubjectKey(subjectKey);

        // Инициализируем остальные поля безопасными дефолтами.
        resetEntry(entry);

        return entry;
    }

    /**
     * Сбрасывает состояние записи троттлинга к базовому состоянию.
     *
     * <p>Используется, когда старая запись уже считается протухшей,
     * но сам объект сущности мы хотим переиспользовать.</p>
     *
     * @param entry запись, которую нужно обнулить
     */
    private void resetEntry(AuthThrottleEntry entry) {

        // Количество попыток — 0, как будто активности еще не было.
        entry.setAttemptCount(0);

         // Время первой ошибки сбрасываем в Instant.EPOCH как "технический маркер отсутствия значения".
        entry.setFirstFailureAt(Instant.EPOCH);

        // Аналогично сбрасываем время последней ошибки.
        entry.setLastFailureAt(Instant.EPOCH);

        // Активной блокировки нет.
        entry.setBlockedUntil(null);

        // Момент истечения тоже ставим в epoch как "еще не рассчитано".
        entry.setExpiresAt(Instant.EPOCH);
    }

    /**
     * Проверяет, считается ли запись устаревшей.
     *
     * <p>Логика двухступенчатая:
     * <ul>
     *   <li>если явно задан expiresAt и он не равен EPOCH — используем его</li>
     *   <li>иначе вычисляем истечение через lastFailureAt + resetAfter</li>
     * </ul>
     * </p>
     *
     * @param entry запись троттлинга
     * @param now текущее время
     * @param policy политика, содержащая resetAfter
     * @return true, если запись больше не актуальна
     */
    private boolean isExpired(AuthThrottleEntry entry, Instant now, AuthThrottleProperties.Policy policy) {

        // Если expiresAt явно установлен и это не технический EPOCH-маркер —
        // считаем запись протухшей, если expiresAt <= now.
        if (entry.getExpiresAt() != null && !entry.getExpiresAt().equals(Instant.EPOCH)) {
            return !entry.getExpiresAt().isAfter(now);
        }

        // Если lastFailureAt отсутствует или равен EPOCH,
        // данных для "естественного истечения" недостаточно — считаем запись неистекшей.
        if (entry.getLastFailureAt() == null || entry.getLastFailureAt().equals(Instant.EPOCH)) {
            return false;
        }

        // Иначе запись устаревает через resetAfter после последней неудачной попытки.
        return entry.getLastFailureAt().plus(policy.getResetAfter()).isBefore(now);
    }

    /**
     * Вычисляет длительность блокировки по политике и количеству попыток.
     *
     * <p>Алгоритм:
     * <ol>
     *   <li>пока attempts <= freeAttempts — блокировки нет</li>
     *   <li>после превышения freeAttempts начинается блокировка</li>
     *   <li>каждые stepAttempts неудач уровень блокировки растет</li>
     *   <li>длительность на каждом уровне удваивается</li>
     *   <li>верхняя граница ограничивается maxBlock</li>
     * </ol>
     * </p>
     *
     * <p>Пример:
     * если freeAttempts=3, stepAttempts=2, baseBlock=1м:
     * <ul>
     *   <li>1..3 попытка — без блокировки</li>
     *   <li>4..5 — 1 минута</li>
     *   <li>6..7 — 2 минуты</li>
     *   <li>8..9 — 4 минуты</li>
     * </ul>
     * </p>
     *
     * @param scope область троттлинга
     * @param attempts текущее число неудачных попыток
     * @param policy политика расчета
     * @return длительность блокировки или null, если блокировать пока не нужно
     */
    private Duration calculateBlockDuration(AuthThrottleScope scope, int attempts, AuthThrottleProperties.Policy policy) {

        // Пока мы не превысили число "бесплатных" попыток, блокировка не нужна.
        if (attempts <= policy.getFreeAttempts()) {
            return null;
        }

        // Защита от некорректной конфигурации: шаг не может быть меньше 1.
        int stepAttempts = Math.max(1, policy.getStepAttempts());

        // Сколько попыток уже сверх "бесплатного" лимита.
        int overflowAttempts = attempts - policy.getFreeAttempts();

        // Уровень блокировки:
        // 1-й уровень начинается сразу после freeAttempts,
        // затем растет каждые stepAttempts.
        int level = 1 + ((overflowAttempts - 1) / stepAttempts);

        // Базовая длительность блокировки.
        Duration block = policy.getBaseBlock();

        // Для LOGIN_EMAIL дополнительно ограничиваем maxBlock одним днем.
        Duration maxBlock = scope == AuthThrottleScope.LOGIN_EMAIL && policy.getMaxBlock().compareTo(MAX_LOGIN_PASSWORD_BLOCK) > 0
                ? MAX_LOGIN_PASSWORD_BLOCK
                : policy.getMaxBlock();

        // На каждом следующем уровне пытаемся удвоить длительность.
        for (int i = 1; i < level; i++) {
            Duration doubled = block.multipliedBy(2);

            // Если удвоение уже достигло или превысило потолок — сразу возвращаем потолок.
            if (doubled.compareTo(maxBlock) >= 0) {
                return maxBlock;
            }

            block = doubled;
        }

        // Финальная страховка: даже если базовый блок уже больше maxBlock,
        // не даем вернуть значение выше потолка.
        return block.compareTo(maxBlock) > 0 ? maxBlock : block;
    }

    /**
     * Определяет источник клиента из HTTP-запроса.
     *
     * <p>Порядок приоритета:
     * <ol>
     *   <li>X-Forwarded-For</li>
     *   <li>X-Real-IP</li>
     *   <li>Forwarded</li>
     *   <li>request.getRemoteAddr()</li>
     * </ol>
     * </p>
     *
     * @param request HTTP-запрос
     * @return нормализованный IP-адрес или `unknown`
     */
    private String resolveClientIp(HttpServletRequest request) {

        // Если request вообще отсутствует — возвращаем безопасное техническое значение.
        if (request == null) {
            return UNKNOWN_SOURCE;
        }

        // X-Forwarded-For может содержать цепочку IP через запятую.
        // Обычно первый IP — это исходный клиент.
        String forwardedFor = firstToken(request.getHeader(HEADER_X_FORWARDED_FOR));
        if (StringUtils.hasText(forwardedFor)) {
            return normalizeIp(forwardedFor);
        }

        // Некоторые прокси передают IP в X-Real-IP.
        String realIp = request.getHeader(HEADER_X_REAL_IP);
        if (StringUtils.hasText(realIp)) {
            return normalizeIp(realIp);
        }

        // Стандартный заголовок RFC 7239: Forwarded: for=...
        String forwardedHeaderIp = extractForwardedFor(request.getHeader(HEADER_FORWARDED));
        if (StringUtils.hasText(forwardedHeaderIp)) {
            return normalizeIp(forwardedHeaderIp);
        }

        // Фоллбэк — IP, который видит servlet container.
        return normalizeIp(request.getRemoteAddr());
    }

    /**
     * Извлекает значение параметра "for=" из заголовка Forwarded.
     *
     * <p>Пример заголовка:
     * Forwarded: for=192.0.2.60;proto=http;by=203.0.113.43</p>
     *
     * <p>Текущая реализация ищет первый сегмент, начинающийся с "for=".</p>
     *
     * @param forwardedHeader значение заголовка Forwarded
     * @return строка IP/узла из for=..., либо null
     */
    private String extractForwardedFor(String forwardedHeader) {

        // Если заголовок пустой — возвращаем null.
        if (!StringUtils.hasText(forwardedHeader)) {
            return null;
        }

        // Разбиваем по ";" и ищем часть вида for=...
        for (String forwardedPart : forwardedHeader.split(";")) {
            String trimmedPart = forwardedPart.trim();

            // regionMatches(..., true, ...) делает сравнение без учета регистра.
            if (trimmedPart.regionMatches(true, 0, FORWARDED_FOR_PREFIX, 0, FORWARDED_FOR_PREFIX.length())) {
                return trimmedPart.substring(4).trim();
            }
        }

        return null;
    }

    /**
     * Нормализует строковое представление IP/адреса клиента.
     *
     * <p>Что делает:
     * <ul>
     *   <li>обрезает пробелы</li>
     *   <li>снимает внешние кавычки</li>
     *   <li>обрабатывает IPv6 в квадратных скобках</li>
     *   <li>пытается убрать порт у IPv4-подобной записи</li>
     *   <li>переводит в lower case</li>
     * </ul>
     * </p>
     *
     * @param candidate исходная строка IP/адреса
     * @return нормализованное значение или `unknown`
     */
    private String normalizeIp(String candidate) {

        // Пустой или null-кандидат превращаем в `unknown`.
        if (!StringUtils.hasText(candidate)) {
            return UNKNOWN_SOURCE;
        }

        // Убираем внешние пробелы.
        String normalized = candidate.trim();

        // Если адрес пришел в кавычках — снимаем их.
        if (normalized.startsWith("\"") && normalized.endsWith("\"") && normalized.length() > 1) {
            normalized = normalized.substring(1, normalized.length() - 1);
        }

        // Если это формат вида [IPv6]:port или [IPv6],
        // берем содержимое между [ и ].
        if (normalized.startsWith("[")) {
            int closingBracket = normalized.indexOf(']');
            if (closingBracket > 0) {
                normalized = normalized.substring(1, closingBracket);
            }

            // Иначе пробуем обработать запись вида IPv4:port.
            // Условие:
            // - содержит точку, значит похоже на IPv4/hostname
            // - двоеточие только одно, значит это, вероятно, порт, а не IPv6
        } else if (normalized.contains(".") && normalized.indexOf(':') == normalized.lastIndexOf(':')) {
            int colonIndex = normalized.lastIndexOf(':');
            if (colonIndex > 0) {
                normalized = normalized.substring(0, colonIndex);
            }
        }

        // Приводим к lower case для единообразия хранения.
        normalized = normalized.trim().toLowerCase(Locale.ROOT);

        // Если после нормализации строка пустая — возвращаем `unknown`.
        return normalized.isBlank() ? UNKNOWN_SOURCE : normalized;
    }

    /**
     * Возвращает первый токен из строки, разделенной запятыми.
     *
     * <p>Используется, например, для X-Forwarded-For,
     * где может быть цепочка IP-адресов.</p>
     *
     * @param headerValue значение заголовка
     * @return первый токен после trim либо null
     */
    private String firstToken(String headerValue) {

        // Пустой заголовок — нет результата.
        if (!StringUtils.hasText(headerValue)) {
            return null;
        }

        // Берем первую часть до первой запятой.
        return headerValue.split(",")[0].trim();
    }

    /**
     * Нормализует email для использования в ключах троттлинга.
     *
     * <p>Текущая нормализация:
     * <ul>
     *   <li>trim</li>
     *   <li>lower case</li>
     * </ul>
     * </p>
     *
     * @param email исходный email
     * @return нормализованный email или пустая строка
     */
    private String normalizeEmail(String email) {

        // Null/пустое значение превращаем в пустую строку.
        if (!StringUtils.hasText(email)) {
            return "";
        }

        // Нормализуем для единообразного сравнения и хеширования.
        return email.trim().toLowerCase(Locale.ROOT);
    }

    /**
     * Вычисляет SHA-256 хеш строки и возвращает его в hex-формате.
     *
     * <p>Используется для того, чтобы:
     * <ul>
     *   <li>не хранить IP/email/password в открытом виде</li>
     *   <li>получить стабильный детерминированный ключ одинаковой длины</li>
     * </ul>
     * </p>
     *
     * @param rawValue исходная строка
     * @return SHA-256 хеш в шестнадцатеричном виде
     *
     * @throws IllegalStateException если алгоритм SHA-256 недоступен
     */
    private String hashKey(String rawValue) {
        try {

            // Получаем экземпляр MessageDigest для SHA-256.
            MessageDigest messageDigest = MessageDigest.getInstance("SHA-256");

            // Считаем хеш от UTF-8 байтов входной строки.
            byte[] digest = messageDigest.digest(rawValue.getBytes(StandardCharsets.UTF_8));

            // Возвращаем результат как hex-строку.
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {

            // На стандартной JVM SHA-256 обычно всегда доступен.
            // Если нет — это инфраструктурная ошибка окружения.
            throw new IllegalStateException("SHA-256 algorithm is unavailable", ex);
        }
    }

    /**
     * Контекст одной попытки логина.
     *
     * <p>Это компактный immutable-объект, в котором собраны
     * уже подготовленные хешированные ключи для всех политик троттлинга.</p>
     *
     * <p>Состав:
     * <ul>
     *   <li>sourceKey — хеш клиента/источника</li>
     *   <li>emailKey — хеш email</li>
     *   <li>passwordKey — хеш пароля</li>
     * </ul>
     * </p>
     *
     * @param sourceKey хеш источника клиента
     * @param emailKey хеш email
     * @param passwordKey хеш пароля
     */
    public record LoginAttemptContext(String sourceKey, String emailKey, String passwordKey) {
    }
}
