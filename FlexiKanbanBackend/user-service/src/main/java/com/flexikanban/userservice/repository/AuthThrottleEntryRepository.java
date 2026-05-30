package com.flexikanban.userservice.repository;

import com.flexikanban.userservice.model.AuthThrottleEntry;
import com.flexikanban.userservice.model.AuthThrottleScope;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Репозиторий для работы с сущностью {@link AuthThrottleEntry}.
 *
 * <p>Назначение:
 * обеспечивает доступ к данным механизма троттлинга аутентификации,
 * то есть к записям, которые описывают:
 * <ul>
 *   <li>количество неудачных попыток</li>
 *   <li>временную блокировку</li>
 *   <li>время жизни записи</li>
 * </ul>
 * </p>
 *
 * <p>Этот репозиторий используется в сценариях, где нужно:
 * <ul>
 *   <li>безопасно читать и изменять запись счётчика попыток</li>
 *   <li>сбрасывать запись после успешной аутентификации</li>
 *   <li>чистить устаревшие записи по TTL</li>
 * </ul>
 * </p>
 *
 * <p>Важно:
 * для записи попыток входа очень критичны race condition проблемы,
 * поэтому здесь используется pessimistic lock для сценария обновления счётчика.</p>
 */
@Repository
public interface AuthThrottleEntryRepository extends JpaRepository<AuthThrottleEntry, UUID> {

    /**
     * Находит запись троттлинга по составному бизнес-ключу
     * (scope + sourceKey + subjectKey) и сразу блокирует её
     * на запись на уровне БД.
     *
     * <p>Назначение:
     * используется в конкурентном сценарии, когда несколько запросов
     * одновременно пытаются:
     * <ul>
     *   <li>прочитать текущий attemptCount</li>
     *   <li>увеличить счётчик</li>
     *   <li>выставить blockedUntil</li>
     *   <li>обновить expiresAt</li>
     * </ul>
     * </p>
     *
     * <p>Аннотация {@link Lock} с режимом {@link LockModeType#PESSIMISTIC_WRITE}
     * означает, что найденная строка будет заблокирована для других транзакций,
     * пока текущая транзакция не завершится.</p>
     *
     * <p>Это помогает избежать ситуации:
     * два параллельных запроса читают одинаковый attemptCount = 4,
     * затем оба увеличивают до 5, хотя реально должно было стать 6.</p>
     *
     * <p>Возвращает {@link Optional}, потому что запись может ещё не существовать,
     * например при первой неудачной попытке для конкретного scope/source/subject.</p>
     *
     * @param scope область применения троттлинга
     * @param sourceKey ключ источника
     * @param subjectKey ключ субъекта
     * @return найденная и заблокированная запись или пустой Optional, если записи ещё нет
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select entry
            from AuthThrottleEntry entry
            where entry.scope = :scope
              and entry.sourceKey = :sourceKey
              and entry.subjectKey = :subjectKey
            """)
    Optional<AuthThrottleEntry> findForUpdate(@Param("scope") AuthThrottleScope scope,
                                             @Param("sourceKey") String sourceKey,
                                             @Param("subjectKey") String subjectKey);

    /**
     * Удаляет запись троттлинга по составному бизнес-ключу.
     *
     * <p>Назначение:
     * обычно используется для "сброса" состояния после успешной аутентификации
     * или после явного снятия ограничений.</p>
     *
     * <p>Пример:
     * если пользователь успешно вошёл в систему,
     * можно удалить накопленную запись неудачных попыток
     * для конкретного scope/source/subject.</p>
     *
     * @param scope область применения троттлинга
     * @param sourceKey ключ источника
     * @param subjectKey ключ субъекта
     */
    void deleteByScopeAndSourceKeyAndSubjectKey(AuthThrottleScope scope, String sourceKey, String subjectKey);

    /**
     * Удаляет все записи, срок жизни которых уже истёк.
     *
     * <p>Назначение:
     * используется фоновыми задачами очистки, чтобы таблица
     * не разрасталась бесконтрольно и не содержала устаревшие записи.</p>
     *
     * <p>Логика:
     * удаляются все записи, у которых {@code expiresAt} меньше переданного значения,
     * где параметр метода обычно равен текущему времени ({@code Instant.now()}).</p>
     *
     * @param expiresAt граничное время; всё, что истекло раньше него, будет удалено
     * @return количество удалённых записей
     */
    long deleteByExpiresAtBefore(Instant expiresAt);
}
