package com.flexikanban.userservice.service;

import com.flexikanban.userservice.dto.UserSessionResponse;
import com.flexikanban.userservice.dto.UserSessionsResponse;
import com.flexikanban.userservice.model.AppUser;
import com.flexikanban.userservice.model.RefreshToken;
import com.flexikanban.userservice.repository.RefreshTokenRepository;
import com.flexikanban.userservice.repository.UserRepository;
import com.flexikanban.userservice.security.OpaqueTokenSupport;
import com.flexikanban.userservice.security.RefreshTokenValidationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Сервис управления refresh-токенами.
 *
 * <p>Назначение:
 * реализует жизненный цикл refresh-токенов:
 * <ul>
 *   <li>создание нового refresh-токена</li>
 *   <li>проверка валидности токена</li>
 *   <li>ротация (rotation) токена</li>
 *   <li>инвалидация токена</li>
 * </ul>
 * </p>
 *
 * <p>Общий подход:
 * <ul>
 *   <li>refresh-токен хранится в базе данных</li>
 *   <li>каждый успешный login создаёт отдельный refresh-токен для конкретной сессии/браузера</li>
 *   <li>при refresh-ротации удаляется только использованный токен текущей сессии</li>
 *   <li>соседние браузеры и устройства того же пользователя не выбиваются новым логином</li>
 *   <li>при истечении срока конкретный токен удаляется</li>
 * </ul>
 * </p>
 *
 * <p>Важно:
 * реализация — stateful (с хранением в БД),
 * а не полностью stateless как JWT access-токены.</p>
 */
@Service
@Slf4j
public class RefreshTokenService {
    /**
     * Длина префикса hash, которую безопасно писать в лог для корреляции инцидентов.
     */
    private static final int TOKEN_HASH_LOG_PREFIX_LENGTH = 12;


    /**
     * Значение TTL по умолчанию, совпадающее с fallback в `@Value`.
     *
     * <p>Оставлено отдельной константой, чтобы unit-тесты и ручное создание сервиса
     * могли использовать тот же предсказуемый срок жизни без поднятия Spring-контекста.</p>
     */
    static final long DEFAULT_REFRESH_TOKEN_DURATION_MS = 1_209_600_000L;

    /**
     * Максимальное число параллельных активных сессий по умолчанию.
     */
    static final int DEFAULT_MAX_ACTIVE_SESSIONS_PER_USER = 5;

    /**
     * Текст, который показываем пользователю,
     * если у сессии нет сохранённого user-agent.
     */
    static final String UNKNOWN_CLIENT_LABEL = "Неизвестное устройство";

    /**
     * Репозиторий refresh-токенов.
     */
    private final RefreshTokenRepository refreshTokenRepository;

    /**
     * Репозиторий пользователей для разрешения email -> userId на переходном этапе.
     */
    private final UserRepository userRepository;

    /**
     * Единый источник текущего времени.
     *
     * <p>Используем общий {@link Clock}, чтобы расчёт срока жизни токена
     * был предсказуем и не расходился с остальными security-компонентами.</p>
     */
    private final Clock clock;

    /**
     * Время жизни refresh-токена (TTL) в миллисекундах.
     */
    private final long refreshTokenDurationMs;

    /**
     * Максимально разрешённое число активных сессий на одного пользователя.
     *
     * <p>Если лимит превышен, сервис завершает самые старые активные сессии.</p>
     */
    private final int maxActiveSessionsPerUser;

    /**
     * Явный конструктор нужен, чтобы:
     * <ul>
     *   <li>получить Clock через DI</li>
     *   <li>получить TTL из конфигурации</li>
     *   <li>провалидировать TTL один раз при старте приложения</li>
     * </ul>
     * </p>
     */
    @Autowired
    public RefreshTokenService(
            RefreshTokenRepository refreshTokenRepository,
            UserRepository userRepository,
            Clock clock,
            @Value("${jwt.refresh-token.expiration-ms:1209600000}") long refreshTokenDurationMs,
            @Value("${security.sessions.max-active-per-user:5}") int maxActiveSessionsPerUser
    ) {
        this.refreshTokenRepository = refreshTokenRepository;
        this.userRepository = userRepository;
        this.clock = clock;

        // Не даём сервису стартовать с нулевым или отрицательным TTL,
        // иначе refresh token либо будет мгновенно истекать, либо логика станет непредсказуемой.
        if (refreshTokenDurationMs <= 0) {
            throw new IllegalArgumentException("jwt.refresh-token.expiration-ms must be positive");
        }
        this.refreshTokenDurationMs = refreshTokenDurationMs;

        // Нулевой или отрицательный лимит параллельных сессий превращает login-flow
        // в непредсказуемое поведение, поэтому режем такую конфигурацию на старте.
        if (maxActiveSessionsPerUser <= 0) {
            throw new IllegalArgumentException("security.sessions.max-active-per-user must be positive");
        }
        this.maxActiveSessionsPerUser = maxActiveSessionsPerUser;
    }

    /**
     * Упрощённый конструктор для unit-тестов и ручного создания сервиса вне Spring.
     *
     * @param refreshTokenRepository репозиторий refresh token
     * @param userRepository репозиторий пользователей
     * @param clock источник текущего времени
     */
    RefreshTokenService(RefreshTokenRepository refreshTokenRepository, UserRepository userRepository, Clock clock) {
        this(
                refreshTokenRepository,
                userRepository,
                clock,
                DEFAULT_REFRESH_TOKEN_DURATION_MS,
                DEFAULT_MAX_ACTIVE_SESSIONS_PER_USER
        );
    }

    /**
     * Создает новый refresh-токен для пользователя.
     *
     * <p>Алгоритм:
     * <ol>
     *   <li>нормализуем email владельца</li>
     *   <li>генерируем новый криптографически случайный токен</li>
     *   <li>сохраняем только его hash в БД</li>
     *   <li>возвращаем сущность с сырым token только в памяти для выдачи cookie</li>
     * </ol>
     * </p>
     *
     * @param email email пользователя (идентификатор владельца токена)
     * @return сохраненный refresh-токен
     */
    @Transactional(transactionManager = "transactionManager")
    public RefreshToken createRefreshToken(String email) {
        return createRefreshToken(email, null);
    }

    /**
     * Создает новый refresh-токен для пользователя с metadata клиента.
     *
     * <p>Каждый login создаёт отдельную session-запись.
     * При превышении лимита активных сессий самые старые записи вытесняются.</p>
     *
     * @param email email пользователя
     * @param userAgent user-agent браузера или клиента
     * @return сохранённый refresh-токен
     */
    @Transactional(transactionManager = "transactionManager")
    public RefreshToken createRefreshToken(String email, String userAgent) {
        String normalizedEmail = normalizeOwnerEmail(email);
        UUID ownerUserId = resolveRequiredOwnerUserId(normalizedEmail);
        Instant now = clock.instant();

        // Сырой токен нужен только для немедленной записи в cookie.
        // Важно: новый login больше не удаляет соседние сессии того же email,
        // чтобы пользователь мог быть залогинен одновременно в нескольких браузерах.
        String rawRefreshToken = OpaqueTokenSupport.generateUrlSafeToken(OpaqueTokenSupport.DEFAULT_TOKEN_BYTE_LENGTH);

        RefreshToken refreshToken = RefreshToken.builder()
                .appUserId(ownerUserId)
                .email(normalizedEmail)
                .createdAt(now)
                .lastUsedAt(now)
                .userAgent(userAgent)
                .expiryDate(now.plusMillis(refreshTokenDurationMs))
                .build();

        // При установке сырого токена entity сама посчитает SHA-256 hash,
        // который и будет храниться в БД.
        refreshToken.setToken(rawRefreshToken);

        RefreshToken savedRefreshToken = refreshTokenRepository.save(refreshToken);
        SessionEvictionResult evictionResult = evictOverflowSessions(ownerUserId, savedRefreshToken.getId(), now);

        log.info(
                "Refresh token issued for ownerEmail={}, sessionId={}, groupingKey={}, client={}, maxActiveLogicalSessions={}, activeRawSessions={}, activeLogicalSessions={}, evictedRawSessions={}, evictedLogicalSessions={}, evictedSessionIds={}, evictedGroupingKeys={}, evictedClients={}",
                maskEmail(normalizedEmail),
                savedRefreshToken.getId(),
                sessionGroupingKey(savedRefreshToken.getUserAgent(), savedRefreshToken.getId()),
                renderClientLabel(savedRefreshToken.getUserAgent()),
                maxActiveSessionsPerUser,
                evictionResult.remainingRawSessionCount(),
                evictionResult.remainingLogicalSessionCount(),
                evictionResult.evictedRawSessionCount(),
                evictionResult.evictedLogicalSessionCount(),
                evictionResult.evictedSessionIds(),
                evictionResult.evictedGroupingKeys(),
                evictionResult.evictedClients()
        );
        return savedRefreshToken;
    }

    /**
     * Проверяет валидность refresh-токена.
     *
     * <p>Алгоритм:
     * <ol>
     *   <li>нормализуем сырой token из cookie</li>
     *   <li>сначала ищем только активную запись через token_hash и legacy fallback</li>
     *   <li>если активной записи нет, делаем полный lookup для различения not-found и expired</li>
     *   <li>если срок истек — удаляем запись и возвращаем ошибку</li>
     *   <li>если запись валидна — возвращаем её</li>
     * </ol>
     * </p>
     *
     * @param token строковое значение refresh-токена
     * @return валидный RefreshToken
     *
     * @throws RefreshTokenValidationException если токен не найден или истек
     */
    @Transactional(transactionManager = "transactionManager")
    public RefreshToken verifyRefreshToken(String token) {
        String normalizedToken = normalizePresentedToken(token);
        Instant now = clock.instant();

        // Сначала пробуем быстрый и безопасный happy-path:
        // репозиторий ищет только неистёкшие записи, сначала по hash, затем по legacy fallback.
        Optional<RefreshToken> activeRefreshToken = refreshTokenRepository.findActiveByToken(normalizedToken, now);
        if (activeRefreshToken.isPresent()) {
            return activeRefreshToken.get();
        }

        // Если активной записи нет, делаем полный lookup ещё раз.
        // Это нужно не ради happy-path, а чтобы корректно отличить:
        // 1) токен вообще не найден,
        // 2) токен найден, но уже истёк и его надо подчистить.
        RefreshToken refreshToken = refreshTokenRepository.findByToken(normalizedToken)
                .orElseThrow(() -> {
                    log.warn(
                            "Refresh token rejected: reason=not_found, tokenLength={}, tokenHashPrefix={}",
                            normalizedToken.length(),
                            tokenHashPrefix(normalizedToken)
                    );
                    return new RefreshTokenValidationException(
                            "REFRESH_TOKEN_NOT_FOUND",
                            "Refresh token not found"
                    );
                });

        if (refreshToken.getExpiryDate().isBefore(now)) {

            log.warn(
                    "Refresh token rejected: reason=expired, ownerEmail={}, sessionId={}, groupingKey={}, client={}, tokenHashPrefix={}",
                    maskEmail(refreshToken.getEmail()),
                    refreshToken.getId(),
                    sessionGroupingKey(refreshToken.getUserAgent(), refreshToken.getId()),
                    renderClientLabel(refreshToken.getUserAgent()),
                    tokenHashPrefix(normalizedToken)
            );

            // Если токен просрочен — удаляем его,
            // чтобы он не продолжал лежать в хранилище как будто рабочий.
            refreshTokenRepository.delete(refreshToken);

            throw new RefreshTokenValidationException(
                    "REFRESH_TOKEN_EXPIRED",
                    "Refresh token expired"
            );
        }

        return refreshToken;
    }

    /**
     * Выполняет ротацию refresh-токена.
     *
     * <p>Что такое rotation:
     * при использовании refresh-токена он сразу становится недействительным,
     * и вместо него выдается новый.</p>
     *
     * @param oldToken старый refresh-токен
     * @return новый refresh-токен
     */
    @Transactional(transactionManager = "transactionManager")
    public RefreshToken rotateRefreshToken(RefreshToken oldToken) {
        return rotateRefreshToken(oldToken, null);
    }

    /**
     * Выполняет ротацию refresh-токена внутри той же session-записи.
     *
     * <p>Стабильный session id важен для UI списка сессий:
     * браузер остаётся той же сессией даже после refresh token rotation.</p>
     *
     * @param oldToken текущая session-запись
     * @param userAgent актуальный user-agent клиента
     * @return обновлённая session-запись с новым сырым token
     */
    @Transactional(transactionManager = "transactionManager")
    public RefreshToken rotateRefreshToken(RefreshToken oldToken, String userAgent) {
        if (oldToken == null) {
            throw new IllegalArgumentException("Refresh token для rotation не должен быть null");
        }

        Instant now = clock.instant();
        String rawRefreshToken = OpaqueTokenSupport.generateUrlSafeToken(OpaqueTokenSupport.DEFAULT_TOKEN_BYTE_LENGTH);

        // Обновляем текущую запись "на месте",
        // чтобы stable session id не менялся после обычного refresh.
        oldToken.setToken(rawRefreshToken);
        oldToken.setExpiryDate(now.plusMillis(refreshTokenDurationMs));
        oldToken.setLastUsedAt(now);
        if (userAgent != null && !userAgent.isBlank()) {
            oldToken.setUserAgent(userAgent);
        }

        RefreshToken rotatedToken = refreshTokenRepository.save(oldToken);
        log.info(
                "Refresh token rotated for ownerEmail={}, sessionId={}, groupingKey={}, client={}, expiresAt={}",
                maskEmail(oldToken.getEmail()),
                oldToken.getId(),
                sessionGroupingKey(oldToken.getUserAgent(), oldToken.getId()),
                renderClientLabel(oldToken.getUserAgent()),
                oldToken.getExpiryDate()
        );
        return rotatedToken;
    }

    /**
     * Возвращает список активных сессий владельца.
     *
     * <p>Текущая сессия определяется по refresh cookie, если она пришла в запросе.
     * Если cookie отсутствует, список всё равно возвращается, просто без current-флага.</p>
     *
     * @param email email владельца
     * @param currentRefreshToken refresh token текущего браузера
     * @return DTO-ответ со списком активных сессий
     */
    @Transactional(transactionManager = "transactionManager", readOnly = true)
    public UserSessionsResponse getActiveSessions(String email, String currentRefreshToken) {
        UUID ownerUserId = resolveRequiredOwnerUserId(normalizeOwnerEmail(email));
        Instant now = clock.instant();
        UUID currentSessionId = resolveCurrentSessionId(currentRefreshToken, ownerUserId, now).orElse(null);

        List<RefreshToken> activeSessions = refreshTokenRepository
                .findAllByAppUserIdAndExpiryDateAfterOrderByLastUsedAtDescCreatedAtDesc(ownerUserId, now);

        Map<String, SessionAggregate> groupedSessions = new LinkedHashMap<>();
        for (RefreshToken activeSession : activeSessions) {
            String groupingKey = sessionGroupingKey(activeSession.getUserAgent(), activeSession.getId());
            SessionAggregate aggregate = groupedSessions.get(groupingKey);
            if (aggregate == null) {
                groupedSessions.put(groupingKey, SessionAggregate.from(activeSession, currentSessionId));
                continue;
            }
            aggregate.merge(activeSession, currentSessionId);
        }

        List<UserSessionResponse> sessionResponses = new ArrayList<>();
        for (SessionAggregate aggregate : groupedSessions.values()) {
            sessionResponses.add(aggregate.toResponse());
        }

        return UserSessionsResponse.success(sessionResponses, maxActiveSessionsPerUser);
    }

    /**
     * Завершает конкретную session-запись владельца.
     *
     * @param email email владельца
     * @param sessionId id завершаемой сессии
     * @param currentRefreshToken refresh token текущего браузера
     * @return true, если пользователь завершил именно текущую сессию
     */
    @Transactional(transactionManager = "transactionManager")
    public boolean terminateOwnedSession(String email, UUID sessionId, String currentRefreshToken) {
        UUID ownerUserId = resolveRequiredOwnerUserId(normalizeOwnerEmail(email));
        UUID normalizedSessionId = requireSessionId(sessionId);
        Instant now = clock.instant();

        RefreshToken ownedSession = refreshTokenRepository.findByIdAndAppUserId(normalizedSessionId, ownerUserId)
                .orElseThrow(() -> new IllegalArgumentException("Сессия не найдена"));

        UUID currentSessionId = resolveCurrentSessionId(currentRefreshToken, ownerUserId, now).orElse(null);
        String targetGroupingKey = sessionGroupingKey(ownedSession.getUserAgent(), ownedSession.getId());
        List<RefreshToken> groupedSessions = refreshTokenRepository
                .findAllByAppUserIdAndExpiryDateAfterOrderByLastUsedAtDescCreatedAtDesc(ownerUserId, now)
                .stream()
                .filter(activeSession -> sessionGroupingKey(activeSession.getUserAgent(), activeSession.getId()).equals(targetGroupingKey))
                .toList();
        List<RefreshToken> sessionsToTerminate = groupedSessions.isEmpty() ? List.of(ownedSession) : groupedSessions;

        boolean currentSessionTerminated = sessionsToTerminate.stream()
                .map(RefreshToken::getId)
                .filter(Objects::nonNull)
                .anyMatch(activeSessionId -> activeSessionId.equals(currentSessionId));

        for (RefreshToken sessionToTerminate : sessionsToTerminate) {
            refreshTokenRepository.delete(sessionToTerminate);
        }
        log.info(
                "Refresh session terminated by ownerEmail={}, sessionId={}, groupingKey={}, client={}, groupedSessions={}, terminatedSessionIds={}, currentSession={}",
                maskEmail(ownedSession.getEmail()),
                normalizedSessionId,
                targetGroupingKey,
                renderClientLabel(ownedSession.getUserAgent()),
                sessionsToTerminate.size(),
                collectSessionIds(sessionsToTerminate),
                currentSessionTerminated
        );
        return currentSessionTerminated;
    }

    /**
     * Проверяет, что access token всё ещё ссылается на активную refresh-сессию.
     *
     * <p>Это позволяет не ждать истечения TTL access token после ручного завершения сессии:
     * как только session-запись удалена, следующий защищённый запрос должен перестать проходить.</p>
     *
     * @param email email владельца access token
     * @param sessionId session_id из access token
     * @return true, если сессия всё ещё активна
     */
    @Transactional(transactionManager = "transactionManager", readOnly = true)
    public boolean isAccessSessionActive(String email, UUID sessionId) {
        UUID ownerUserId = resolveRequiredOwnerUserId(normalizeOwnerEmail(email));
        UUID normalizedSessionId = requireSessionId(sessionId);
        Instant now = clock.instant();

        return refreshTokenRepository.findByIdAndAppUserIdAndExpiryDateAfter(normalizedSessionId, ownerUserId, now).isPresent();
    }

    /**
     * Инвалидирует refresh-токен по его значению.
     *
     * <p>Используется, например:
     * <ul>
     *   <li>при logout пользователя</li>
     *   <li>при подозрительной активности</li>
     *   <li>при смене пароля</li>
     * </ul>
     * </p>
     *
     * @param token строковое значение refresh-токена
     */
    @Transactional(transactionManager = "transactionManager")
    public void invalidate(String token) {

        // Пустой token для logout считаем безопасным no-op,
        // чтобы операция выхода оставалась идемпотентной.
        if (token == null || token.isBlank()) {
            return;
        }

        String normalizedToken = token.trim();
        Optional<RefreshToken> existingRefreshToken = refreshTokenRepository.findByToken(normalizedToken);
        refreshTokenRepository.deleteByToken(normalizedToken);
        if (existingRefreshToken.isPresent()) {
            RefreshToken refreshToken = existingRefreshToken.get();
            log.info(
                    "Refresh token invalidated explicitly for ownerEmail={}, sessionId={}, groupingKey={}, client={}, tokenHashPrefix={}",
                    maskEmail(refreshToken.getEmail()),
                    refreshToken.getId(),
                    sessionGroupingKey(refreshToken.getUserAgent(), refreshToken.getId()),
                    renderClientLabel(refreshToken.getUserAgent()),
                    tokenHashPrefix(normalizedToken)
            );
            return;
        }

        log.info(
                "Refresh token invalidated explicitly for unknown tokenHashPrefix={}",
                tokenHashPrefix(normalizedToken)
        );
    }

    /**
     * Нормализует email владельца refresh token до того же вида,
     * который хранится в сущности и используется при запросах.
     */
    private String normalizeOwnerEmail(String rawEmail) {
        String normalizedEmail = rawEmail == null ? "" : rawEmail.trim().toLowerCase(Locale.ROOT);
        if (normalizedEmail.isBlank()) {
            throw new IllegalArgumentException("Email владельца refresh token не должен быть пустым");
        }
        return normalizedEmail;
    }

    /**
     * Разрешает нормализованный email в внутренний UUID пользователя.
     */
    private UUID resolveRequiredOwnerUserId(String normalizedEmail) {
        return userRepository.findByWho_Email(normalizedEmail)
                .map(AppUser::getId)
                .filter(Objects::nonNull)
                .orElseThrow(() -> new IllegalStateException("Владелец refresh token не найден"));
    }

    /**
     * Проверяет, что предъявленный клиентом токен непустой.
     */
    private String normalizePresentedToken(String rawToken) {
        String normalizedToken = rawToken == null ? "" : rawToken.trim();
        if (normalizedToken.isBlank()) {
            log.warn("Refresh token rejected: reason=missing");
            throw new RefreshTokenValidationException(
                    "REFRESH_TOKEN_MISSING",
                    "Refresh token is missing"
            );
        }
        return normalizedToken;
    }

    /**
     * Маскирует email для безопасного логирования.
     */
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

    /**
     * Определяет, какая session-запись принадлежит текущей cookie.
     */
    private Optional<UUID> resolveCurrentSessionId(String currentRefreshToken, UUID ownerUserId, Instant now) {
        if (currentRefreshToken == null || currentRefreshToken.isBlank()) {
            return Optional.empty();
        }

        return refreshTokenRepository.findActiveByToken(currentRefreshToken.trim(), now)
                .filter(refreshToken -> ownerUserId.equals(refreshToken.getAppUserId()))
                .map(RefreshToken::getId);
    }

    /**
     * Ограничивает число активных параллельных сессий пользователя.
     *
     * @return сколько старых сессий было вытеснено
     */
    private SessionEvictionResult evictOverflowSessions(UUID ownerUserId, UUID protectedSessionId, Instant now) {
        List<RefreshToken> activeSessions = refreshTokenRepository
                .findAllByAppUserIdAndExpiryDateAfterOrderByLastUsedAtAscCreatedAtAsc(ownerUserId, now);
        LinkedHashMap<String, List<RefreshToken>> groupedSessions = groupSessionsByGroupingKey(activeSessions);

        int logicalGroupsToEvict = groupedSessions.size() - maxActiveSessionsPerUser;
        if (logicalGroupsToEvict <= 0) {
            return SessionEvictionResult.none(activeSessions.size(), groupedSessions.size());
        }

        String protectedGroupingKey = findGroupingKeyBySessionId(groupedSessions, protectedSessionId);
        int evictedRawSessions = 0;
        int evictedLogicalSessions = 0;
        List<UUID> evictedSessionIds = new ArrayList<>();
        List<String> evictedGroupingKeys = new ArrayList<>();
        List<String> evictedClients = new ArrayList<>();

        for (Map.Entry<String, List<RefreshToken>> groupedSessionEntry : groupedSessions.entrySet()) {
            if (evictedLogicalSessions >= logicalGroupsToEvict) {
                break;
            }
            if (protectedGroupingKey != null && protectedGroupingKey.equals(groupedSessionEntry.getKey())) {
                continue;
            }

            for (RefreshToken activeSession : groupedSessionEntry.getValue()) {
                refreshTokenRepository.delete(activeSession);
                if (activeSession.getId() != null) {
                    evictedSessionIds.add(activeSession.getId());
                }
                evictedRawSessions++;
            }
            evictedLogicalSessions++;
            evictedGroupingKeys.add(groupedSessionEntry.getKey());
            evictedClients.add(renderClientLabel(groupedSessionEntry.getValue().get(0).getUserAgent()));
        }
        return new SessionEvictionResult(
                evictedRawSessions,
                evictedLogicalSessions,
                Math.max(activeSessions.size() - evictedRawSessions, 0),
                Math.max(groupedSessions.size() - evictedLogicalSessions, 0),
                List.copyOf(evictedSessionIds),
                List.copyOf(evictedGroupingKeys),
                List.copyOf(evictedClients)
        );
    }

    private LinkedHashMap<String, List<RefreshToken>> groupSessionsByGroupingKey(List<RefreshToken> activeSessions) {
        LinkedHashMap<String, List<RefreshToken>> groupedSessions = new LinkedHashMap<>();
        for (RefreshToken activeSession : activeSessions) {
            String groupingKey = sessionGroupingKey(activeSession.getUserAgent(), activeSession.getId());
            groupedSessions.computeIfAbsent(groupingKey, ignored -> new ArrayList<>()).add(activeSession);
        }
        return groupedSessions;
    }

    private String findGroupingKeyBySessionId(Map<String, List<RefreshToken>> groupedSessions, UUID sessionId) {
        if (sessionId == null) {
            return null;
        }

        for (Map.Entry<String, List<RefreshToken>> groupedSessionEntry : groupedSessions.entrySet()) {
            for (RefreshToken activeSession : groupedSessionEntry.getValue()) {
                if (sessionId.equals(activeSession.getId())) {
                    return groupedSessionEntry.getKey();
                }
            }
        }
        return null;
    }

    private List<UUID> collectSessionIds(List<RefreshToken> sessions) {
        return sessions.stream()
                .map(RefreshToken::getId)
                .filter(Objects::nonNull)
                .toList();
    }

    private String tokenHashPrefix(String normalizedToken) {
        String tokenHash = OpaqueTokenSupport.sha256Hex(normalizedToken);
        return tokenHash.substring(0, Math.min(TOKEN_HASH_LOG_PREFIX_LENGTH, tokenHash.length()));
    }

    /**
     * Возвращает user-friendly подпись клиента.
     */
    static String renderClientLabel(String userAgent) {
        String normalizedUserAgent = normalizeUserAgent(userAgent);
        if (normalizedUserAgent == null) {
            return UNKNOWN_CLIENT_LABEL;
        }

        String normalizedLower = normalizedUserAgent.toLowerCase(Locale.ROOT);
        if (normalizedLower.startsWith("python-requests/")) {
            String version = normalizedUserAgent.substring("python-requests/".length()).trim();
            return version.isEmpty() ? "Python Requests" : "Python Requests " + version;
        }
        if (normalizedLower.startsWith("postmanruntime/")) {
            return "Postman Runtime";
        }
        if (normalizedLower.startsWith("curl/")) {
            return "curl";
        }
        if (normalizedLower.startsWith("okhttp/")) {
            return "OkHttp";
        }

        String clientName = detectClientName(normalizedLower);
        String platformName = detectPlatformName(normalizedLower);
        if (clientName != null && platformName != null) {
            return clientName + " on " + platformName;
        }
        if (clientName != null) {
            return clientName;
        }

        return normalizedUserAgent;
    }

    /**
     * Проверяет, что session id пришёл и имеет осмысленное значение.
     */
    private UUID requireSessionId(UUID sessionId) {
        if (sessionId == null) {
            throw new IllegalArgumentException("Идентификатор сессии не должен быть пустым");
        }
        return sessionId;
    }

    static String sessionGroupingKey(String userAgent, UUID sessionId) {
        String normalizedUserAgent = normalizeUserAgent(userAgent);
        if (normalizedUserAgent != null) {
            return "ua:" + normalizedUserAgent.toLowerCase(Locale.ROOT);
        }
        if (sessionId != null) {
            return "session:" + sessionId;
        }
        return "unknown:" + UNKNOWN_CLIENT_LABEL;
    }

    private static String normalizeUserAgent(String userAgent) {
        if (userAgent == null) {
            return null;
        }
        String normalizedUserAgent = userAgent.trim();
        return normalizedUserAgent.isBlank() ? null : normalizedUserAgent;
    }

    private static String detectClientName(String normalizedLower) {
        if (normalizedLower.contains("edg/")) {
            return "Edge";
        }
        if (normalizedLower.contains("opr/") || normalizedLower.contains("opera")) {
            return "Opera";
        }
        if (normalizedLower.contains("firefox/")) {
            return "Firefox";
        }
        if (normalizedLower.contains("chrome/") || normalizedLower.contains("crios/")) {
            return "Chrome";
        }
        if (normalizedLower.contains("safari/") && normalizedLower.contains("version/")) {
            return "Safari";
        }
        return null;
    }

    private static String detectPlatformName(String normalizedLower) {
        if (normalizedLower.contains("iphone")) {
            return "iPhone";
        }
        if (normalizedLower.contains("ipad")) {
            return "iPad";
        }
        if (normalizedLower.contains("android")) {
            return "Android";
        }
        if (normalizedLower.contains("windows")) {
            return "Windows";
        }
        if (normalizedLower.contains("mac os x") || normalizedLower.contains("macintosh")) {
            return "macOS";
        }
        if (normalizedLower.contains("linux")) {
            return "Linux";
        }
        return null;
    }

    private static Instant earlierInstant(Instant left, Instant right) {
        if (left == null) {
            return right;
        }
        if (right == null) {
            return left;
        }
        return left.isBefore(right) ? left : right;
    }

    private static Instant laterInstant(Instant left, Instant right) {
        if (left == null) {
            return right;
        }
        if (right == null) {
            return left;
        }
        return left.isAfter(right) ? left : right;
    }

    private static final class SessionAggregate {
        private UUID representativeId;
        private Instant createdAt;
        private Instant lastUsedAt;
        private Instant expiresAt;
        private final String client;
        private boolean current;
        private int sessionCount;

        private SessionAggregate(UUID representativeId,
                                 Instant createdAt,
                                 Instant lastUsedAt,
                                 Instant expiresAt,
                                 String client,
                                 boolean current,
                                 int sessionCount) {
            this.representativeId = representativeId;
            this.createdAt = createdAt;
            this.lastUsedAt = lastUsedAt;
            this.expiresAt = expiresAt;
            this.client = client;
            this.current = current;
            this.sessionCount = sessionCount;
        }

        private static SessionAggregate from(RefreshToken session, UUID currentSessionId) {
            boolean sessionIsCurrent = session.getId() != null && session.getId().equals(currentSessionId);
            return new SessionAggregate(
                    session.getId(),
                    session.getCreatedAt(),
                    session.getLastUsedAt(),
                    session.getExpiryDate(),
                    renderClientLabel(session.getUserAgent()),
                    sessionIsCurrent,
                    1
            );
        }

        private void merge(RefreshToken session, UUID currentSessionId) {
            sessionCount++;
            createdAt = earlierInstant(createdAt, session.getCreatedAt());
            lastUsedAt = laterInstant(lastUsedAt, session.getLastUsedAt());
            expiresAt = laterInstant(expiresAt, session.getExpiryDate());

            boolean sessionIsCurrent = session.getId() != null && session.getId().equals(currentSessionId);
            if (sessionIsCurrent) {
                representativeId = session.getId();
                current = true;
            } else if (representativeId == null) {
                representativeId = session.getId();
            }
        }

        private UserSessionResponse toResponse() {
            return UserSessionResponse.builder()
                    .id(representativeId)
                    .createdAt(createdAt)
                    .lastUsedAt(lastUsedAt)
                    .expiresAt(expiresAt)
                    .client(client)
                    .current(current)
                    .sessionCount(sessionCount)
                    .build();
        }
    }

    private record SessionEvictionResult(
            int evictedRawSessionCount,
            int evictedLogicalSessionCount,
            int remainingRawSessionCount,
            int remainingLogicalSessionCount,
            List<UUID> evictedSessionIds,
            List<String> evictedGroupingKeys,
            List<String> evictedClients
    ) {
        private static SessionEvictionResult none(int remainingRawSessionCount, int remainingLogicalSessionCount) {
            return new SessionEvictionResult(
                    0,
                    0,
                    remainingRawSessionCount,
                    remainingLogicalSessionCount,
                    List.of(),
                    List.of(),
                    List.of()
            );
        }
    }

}
