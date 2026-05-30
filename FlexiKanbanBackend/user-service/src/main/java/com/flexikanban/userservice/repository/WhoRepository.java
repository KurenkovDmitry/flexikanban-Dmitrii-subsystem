package com.flexikanban.userservice.repository;

import com.flexikanban.userservice.model.Who;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Репозиторий для работы с сущностью {@link Who}.
 *
 * <p>Назначение:
 * управление идентификационными и контактными данными пользователя,
 * такими как email и связанные коммуникационные данные.</p>
 *
 * <p>Основные сценарии:
 * <ul>
 *   <li>поиск пользователя по email</li>
 *   <li>получение списка email для маркетинговых рассылок</li>
 * </ul>
 * </p>
 *
 * <p>Важно:
 * email является ключевым идентификатором пользователя,
 * поэтому его корректность и уникальность критичны.</p>
 */
@Repository
public interface WhoRepository extends JpaRepository<Who, UUID> {

    /**
     * Находит запись Who по email.
     *
     * <p>Назначение:
     * используется для:
     * <ul>
     *   <li>поиска пользователя при регистрации/логине</li>
     *   <li>проверки существования email</li>
     * </ul>
     * </p>
     *
     * @param email email пользователя
     * @return найденная сущность Who или пустой Optional
     */
    Optional<Who> findByEmail(String email);

    /**
     * Быстро проверяет наличие записи по email без загрузки всей сущности.
     *
     * <p>Метод полезен для легковесных pre-check сценариев,
     * где важен только факт существования пользователя.</p>
     *
     * @param email email пользователя
     * @return true, если запись существует
     */
    boolean existsByEmail(String email);

    /**
     * Возвращает список email пользователей,
     * подписанных на маркетинговую рассылку.
     *
     * <p>Условия:
     * <ul>
     *   <li>marketingNewsletterSubscribed = true</li>
     *   <li>marketingConsentGivenAt != null</li>
     *   <li>enable = true (пользователь активен)</li>
     *   <li>locked = false (не заблокирован)</li>
     *   <li>email не null</li>
     * </ul>
     * </p>
     *
     * <p>Назначение:
     * используется для формирования списка получателей рассылки.</p>
     *
     * <p>Важно:
     * метод возвращает только email (projection),
     * а не всю сущность Who — это эффективнее по памяти и скорости.</p>
     *
     * @return список email пользователей
     */
    @Query("""
            select distinct lower(trim(w.email))
            from Who w
            where w.appUser.marketingNewsletterSubscribed = true
              and w.appUser.marketingConsentGivenAt is not null
              and w.appUser.enable = true
              and w.appUser.locked = false
              and w.email is not null
              and length(trim(w.email)) > 0
            order by lower(trim(w.email)) asc
            """)
    List<String> findEmailsForMarketingNewsletter();
}
