package com.flexikanban.userservice.outbox;

import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

/**
 * Репозиторий для работы с таблицей outbox (OutboxEvent).
 *
 * <p>Назначение:
 * предоставляет CRUD-операции и специализированные методы выборки
 * для обработки outbox-событий.</p>
 *
 * <p>Используется в:
 * <ul>
 *   <li>OutboxProcessor — для получения событий на отправку</li>
 *   <li>OutboxService — для управления состоянием событий</li>
 * </ul>
 * </p>
 *
 * <p>Работает через Spring Data JPA:
 * реализация генерируется автоматически на основе имени метода.</p>
 */
@Repository
public interface OutboxRepository extends JpaRepository<OutboxEvent, Long> {

    /**
     * Получает ограниченное количество событий по статусу,
     * отсортированных по времени создания (от старых к новым).
     *
     * <p>Назначение:
     * используется для батчевой обработки событий (например, отправка в Kafka).</p>
     *
     * <p>Логика метода:
     * <ul>
     *   <li>фильтрует по полю status</li>
     *   <li>сортирует по createdAt ASC</li>
     *   <li>ограничивает результат размером, переданным в pageable</li>
     * </ul>
     * </p>
     *
     * <p>Пример использования:
     * <pre>
     * findByStatusOrderByCreatedAtAsc(OutboxStatus.PENDING, PageRequest.of(0, 10))
     * </pre>
     * </p>
     *
     * @param status статус событий (например: PENDING, FAILED)
     * @param pageable ограничение и размер пачки для батчевой обработки
     * @return список событий в пределах переданного batch size
     */
    List<OutboxEvent> findByStatusOrderByCreatedAtAsc(OutboxStatus status, Pageable pageable);

    /**
     * Пытается "захватить" событие в работу через compare-and-set переход статуса.
     *
     * <p>Зачем нужен отдельный update:
     * если два инстанса одновременно прочитали один и тот же {@code PENDING} event,
     * только один из них должен реально начать publish в Kafka.</p>
     *
     * @return количество обновлённых строк; {@code 1} означает, что событие успешно захвачено
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Transactional(transactionManager = "transactionManager")
    @Query("""
            update OutboxEvent event
               set event.status = :nextStatus,
                   event.updatedAt = :updatedAt
             where event.id = :eventId
               and event.status = :expectedStatus
            """)
    int moveToStatusIfCurrent(
            @Param("eventId") Long eventId,
            @Param("expectedStatus") OutboxStatus expectedStatus,
            @Param("nextStatus") OutboxStatus nextStatus,
            @Param("updatedAt") Instant updatedAt
    );

    /**
     * Переводит событие в {@code FAILED} и увеличивает счётчик попыток,
     * только если текущий статус совпадает с ожидаемым.
     *
     * <p>Такой переход нужен и для локального publish failure, и для downstream failed ack,
     * но мы сознательно не даём менять запись из любого состояния:
     * это защищает от поломанных или поздних ack.</p>
     *
     * @return количество обновлённых строк; {@code 1} означает, что переход применился
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Transactional(transactionManager = "transactionManager")
    @Query("""
            update OutboxEvent event
               set event.status = :failedStatus,
                   event.retries = event.retries + 1,
                   event.updatedAt = :updatedAt
             where event.id = :eventId
               and event.status = :expectedStatus
            """)
    int markAsFailedIfCurrent(
            @Param("eventId") Long eventId,
            @Param("expectedStatus") OutboxStatus expectedStatus,
            @Param("failedStatus") OutboxStatus failedStatus,
            @Param("updatedAt") Instant updatedAt
    );

    /**
     * Удаляет запись только если она всё ещё находится в ожидаемом статусе.
     *
     * <p>Это защищает от late/duplicate ack, которые могли прийти уже после того,
     * как событие стало {@code FAILED} или было изменено другим процессом.</p>
     *
     * @return количество удалённых строк
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Transactional(transactionManager = "transactionManager")
    @Query("""
            delete from OutboxEvent event
             where event.id = :eventId
               and event.status = :expectedStatus
            """)
    int deleteByIdAndStatus(
            @Param("eventId") Long eventId,
            @Param("expectedStatus") OutboxStatus expectedStatus
    );
}
