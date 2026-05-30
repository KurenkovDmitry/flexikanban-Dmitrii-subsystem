package com.flexikanban.userservice.repository;

import com.flexikanban.userservice.model.RefreshToken;
import com.flexikanban.userservice.security.OpaqueTokenSupport;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Репозиторий для работы с сущностью {@link RefreshToken}.
 *
 * <p>Назначение:
 * управление refresh-токенами, которые используются для обновления access-токенов
 * без повторной аутентификации пользователя.</p>
 *
 * <p>Основные задачи:
 * <ul>
 *   <li>поиск токена при попытке refresh</li>
 *   <li>удаление токена текущей сессии (logout, revoke)</li>
 *   <li>массовый отзыв всех сессий владельца при отдельном административном use-case</li>
 *   <li>контроль количества активных токенов</li>
 * </ul>
 * </p>
 *
 * <p>Важно:
 * refresh-токены — это чувствительные данные безопасности.
 * Неправильная работа с ними может привести к компрометации аккаунтов.</p>
 */
@Repository
public interface RefreshTokenRepository extends JpaRepository<RefreshToken, UUID> {

    /**
     * Находит refresh-токен по SHA-256 hash.
     *
     * <p>Это основной lookup для всех новых токенов,
     * которые больше не сохраняются в БД в открытом виде.</p>
     *
     * @param tokenHash SHA-256 hash сырого refresh token
     * @return найденный токен или пустой Optional
     */
    Optional<RefreshToken> findByTokenHash(String tokenHash);

    /**
     * Находит legacy refresh-токен по plaintext значению.
     *
     * <p>Метод нужен только на переходный период,
     * пока в системе ещё могут жить старые токены, выпущенные до hash-rollout.</p>
     *
     * @param legacyToken сырой legacy token
     * @return найденный токен или пустой Optional
     */
    Optional<RefreshToken> findByLegacyToken(String legacyToken);

    /**
     * Сохраняем старую сигнатуру для совместимости тестов и соседнего кода.
     *
     * <p>Внутри метод уже использует новый dual-read контракт:
     * сначала hash, затем временный legacy plaintext fallback.</p>
     *
     * @param token сырой токен, предъявленный клиентом
     * @return найденный токен или пустой Optional
     */
    default Optional<RefreshToken> findByToken(String token) {
        if (token == null || token.trim().isEmpty()) {
            return Optional.empty();
        }

        String normalizedToken = token.trim();
        return findByTokenHash(OpaqueTokenSupport.sha256Hex(normalizedToken))
                .or(() -> findByLegacyToken(normalizedToken));
    }

    /**
     * Находит только ещё не истёкший refresh-токен по SHA-256 hash.
     *
     * <p>Это помогает сразу отсечь просроченные записи на уровне SQL,
     * не таща их в бизнес-логику без необходимости.</p>
     *
     * @param tokenHash SHA-256 hash сырого refresh token
     * @param instant текущий момент времени
     * @return найденный активный токен или пустой Optional
     */
    Optional<RefreshToken> findByTokenHashAndExpiryDateAfter(String tokenHash, Instant instant);

    /**
     * Находит только ещё не истёкший legacy refresh-токен по plaintext значению.
     *
     * <p>Метод нужен только на переходный период, пока в БД ещё живут
     * старые записи до полного отказа от plaintext-колонки.</p>
     *
     * @param legacyToken сырой legacy token
     * @param instant текущий момент времени
     * @return найденный активный токен или пустой Optional
     */
    Optional<RefreshToken> findByLegacyTokenAndExpiryDateAfter(String legacyToken, Instant instant);

    /**
     * Ищет только активный refresh-токен по сырому значению.
     *
     * <p>Назначение:
     * быстрый и безопасный lookup для основного refresh-flow,
     * где просроченные токены не считаются валидным результатом.</p>
     *
     * @param token сырой токен, предъявленный клиентом
     * @param now текущее время сервиса
     * @return найденный активный токен или пустой Optional
     */
    default Optional<RefreshToken> findActiveByToken(String token, Instant now) {
        if (token == null || token.trim().isEmpty() || now == null) {
            return Optional.empty();
        }

        String normalizedToken = token.trim();
        return findByTokenHashAndExpiryDateAfter(OpaqueTokenSupport.sha256Hex(normalizedToken), now)
                .or(() -> findByLegacyTokenAndExpiryDateAfter(normalizedToken, now));
    }

    /**
     * Удаляет все refresh-токены пользователя по его внутреннему UUID.
     */
    void deleteAllByAppUserId(UUID appUserId);

    /**
     * Возвращает все активные сессии пользователя в порядке от самых свежих к старым.
     */
    List<RefreshToken> findAllByAppUserIdAndExpiryDateAfterOrderByLastUsedAtDescCreatedAtDesc(UUID appUserId, Instant instant);

    /**
     * Возвращает все активные сессии пользователя в порядке от самых старых к новым.
     */
    List<RefreshToken> findAllByAppUserIdAndExpiryDateAfterOrderByLastUsedAtAscCreatedAtAsc(UUID appUserId, Instant instant);

    /**
     * Ищет session-запись по её UUID и владельцу.
     */
    Optional<RefreshToken> findByIdAndAppUserId(UUID id, UUID appUserId);

    /**
     * Ищет активную session-запись по UUID и владельцу.
     */
    Optional<RefreshToken> findByIdAndAppUserIdAndExpiryDateAfter(UUID id, UUID appUserId, Instant instant);

    /**
     * Удаляет refresh-токен по SHA-256 hash.
     *
     * <p>Используется при logout или отзыве токена.</p>
     *
     * @param tokenHash hash токена
     */
    void deleteByTokenHash(String tokenHash);

    /**
     * Удаляет legacy refresh-токен по plaintext значению.
     *
     * <p>Нужен только для обратной совместимости на период rollout.</p>
     *
     * @param legacyToken сырой legacy token
     */
    void deleteByLegacyToken(String legacyToken);

    /**
     * Совместимый delete по сырому токену.
     *
     * <p>Нужен, чтобы старые тесты и возможный соседний код
     * не знали о деталях dual-storage rollout.</p>
     *
     * @param token сырой токен
     */
    default void deleteByToken(String token) {
        if (token == null || token.trim().isEmpty()) {
            return;
        }

        String normalizedToken = token.trim();
        deleteByTokenHash(OpaqueTokenSupport.sha256Hex(normalizedToken));
        deleteByLegacyToken(normalizedToken);
    }

    /**
     * Удаляет все refresh-токены, которые уже истекли.
     *
     * <p>Метод нужен для фоновой cleanup-задачи,
     * чтобы таблица `refresh_tokens` не копила просроченный мусор.</p>
     *
     * @param instant граничный момент времени
     * @return количество удалённых строк
     */
    long deleteByExpiryDateBefore(Instant instant);

    /**
     * Считает количество активных токенов (ещё не истёкших).
     *
     * <p>Назначение:
     * <ul>
     *   <li>ограничение количества активных сессий</li>
     *   <li>мониторинг</li>
     * </ul>
     * </p>
     *
     * @param instant текущее время
     * @return количество токенов с expiryDate > instant
     */
    long countByExpiryDateAfter(Instant instant);
}
