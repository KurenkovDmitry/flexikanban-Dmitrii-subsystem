package com.flexikanban.userservice.repository;

import com.flexikanban.userservice.model.ConfirmationToken;
import com.flexikanban.userservice.security.OpaqueTokenSupport;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

/**
 * Репозиторий для работы с сущностью {@link ConfirmationToken}.
 *
 * <p>Назначение:
 * управление токенами подтверждения (email verification, активация аккаунта,
 * восстановление пароля и т.д.).</p>
 *
 * <p>Предоставляет:
 * <ul>
 *   <li>поиск токена по его значению</li>
 *   <li>подсчёт активных (неподтверждённых и не истёкших) токенов</li>
 * </ul>
 * </p>
 *
 * <p>Важно:
 * токены — чувствительная часть системы, поэтому операции должны быть
 * безопасными и эффективными (особенно поиск по token).</p>
 */
@Repository
public interface ConfirmationTokenRepository extends JpaRepository<ConfirmationToken, UUID> {

    /**
     * Находит токен по SHA-256 hash.
     *
     * <p>Это основной lookup для всех новых токенов подтверждения,
     * которые больше не сохраняются в БД в открытом виде.</p>
     *
     * @param tokenHash SHA-256 hash сырого confirmation token
     * @return найденный токен или пустой Optional
     */
    Optional<ConfirmationToken> findByTokenHash(String tokenHash);

    /**
     * Находит legacy токен по plaintext значению.
     *
     * <p>Метод нужен только на переходный период,
     * пока ещё есть ссылки подтверждения, выпущенные до hash-rollout.</p>
     *
     * @param legacyToken старое plaintext значение токена
     * @return найденный токен или пустой Optional
     */
    Optional<ConfirmationToken> findByLegacyToken(String legacyToken);

    /**
     * Сохраняем старую сигнатуру для совместимости тестов и переходного кода.
     *
     * <p>Внутри lookup уже использует dual-read:
     * сначала hash, затем временный legacy plaintext fallback.</p>
     *
     * @param token сырой confirmation token
     * @return найденный токен или пустой Optional
     */
    default Optional<ConfirmationToken> findByToken(String token) {
        if (token == null || token.trim().isEmpty()) {
            return Optional.empty();
        }

        String normalizedToken = token.trim();
        return findByTokenHash(OpaqueTokenSupport.sha256Hex(normalizedToken))
                .or(() -> findByLegacyToken(normalizedToken));
    }

    /**
     * Находит неподтверждённый токен по SHA-256 hash.
     *
     * <p>Метод удобен для сценариев, где не нужен повторный анализ
     * уже использованных токенов и можно сразу отсечь `confirmedAt != null`.</p>
     *
     * @param tokenHash SHA-256 hash сырого confirmation token
     * @return найденный неподтверждённый токен или пустой Optional
     */
    Optional<ConfirmationToken> findByTokenHashAndConfirmedAtIsNull(String tokenHash);

    /**
     * Находит неподтверждённый legacy токен по plaintext значению.
     *
     * <p>Используется только на переходный период, пока ещё живут
     * старые confirmation-ссылки с plaintext token.</p>
     *
     * @param legacyToken старое plaintext значение токена
     * @return найденный неподтверждённый токен или пустой Optional
     */
    Optional<ConfirmationToken> findByLegacyTokenAndConfirmedAtIsNull(String legacyToken);

    /**
     * Ищет только неподтверждённый токен по сырому значению.
     *
     * <p>Это вспомогательный dual-read lookup для сценариев,
     * где уже подтверждённый токен надо считать недействительным без дополнительной логики.</p>
     *
     * @param token сырой confirmation token
     * @return найденный неподтверждённый токен или пустой Optional
     */
    default Optional<ConfirmationToken> findUnconfirmedByToken(String token) {
        if (token == null || token.trim().isEmpty()) {
            return Optional.empty();
        }

        String normalizedToken = token.trim();
        return findByTokenHashAndConfirmedAtIsNull(OpaqueTokenSupport.sha256Hex(normalizedToken))
                .or(() -> findByLegacyTokenAndConfirmedAtIsNull(normalizedToken));
    }

    /**
     * Считает количество активных токенов:
     * <ul>
     *   <li>ещё не подтверждённых (confirmedAt IS NULL)</li>
     *   <li>и не истёкших (expiresAt > now)</li>
     * </ul>
     *
     * <p>Назначение:
     * может использоваться для:
     * <ul>
     *   <li>ограничения количества активных токенов</li>
     *   <li>защиты от спама (например повторная регистрация)</li>
     *   <li>аналитики</li>
     * </ul>
     * </p>
     *
     * @param now текущее время
     * @return количество активных токенов
     */
    long countByConfirmedAtIsNullAndExpiresAtAfter(LocalDateTime now);

    /**
     * Удаляет все confirmation token, которые уже истекли.
     *
     * <p>Метод предназначен для фоновой очистки таблицы,
     * чтобы в ней не копились старые непригодные ссылки подтверждения.</p>
     *
     * @param now граничный момент времени
     * @return количество удалённых строк
     */
    long deleteByExpiresAtBefore(LocalDateTime now);
}
