package com.flexikanban.userservice.repository;

import com.flexikanban.userservice.model.AppUser;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

/**
 * Репозиторий для работы с сущностью {@link AppUser},
 * ориентированный на сценарии аутентификации/идентификации пользователя.
 *
 * <p>Назначение:
 * <ul>
 *   <li>поиск пользователя по email (через связанную сущность Who)</li>
 *   <li>использование в auth-flow (login, registration, validation)</li>
 * </ul>
 * </p>
 *
 * <p>Отличие от {@link AppUserRepository}:
 * данный репозиторий ориентирован на бизнес-логику аутентификации,
 * тогда как AppUserRepository больше про аналитику и общие выборки.</p>
 *
 * <p>Важно:
 * email хранится не в AppUser напрямую, а в связанной сущности Who,
 * поэтому используется вложенный путь: who.email</p>
 */
@Repository
public interface UserRepository extends JpaRepository<AppUser, UUID> {

    /**
     * Находит пользователя по email через связанную сущность Who.
     *
     * <p>Spring Data JPA автоматически построит JOIN:
     * AppUser -> Who -> email</p>
     *
     * <p>Назначение:
     * основной метод для:
     * <ul>
     *   <li>логина</li>
     *   <li>проверки существования пользователя</li>
     *   <li>восстановления пароля</li>
     * </ul>
     * </p>
     *
     * @param email email пользователя
     * @return найденный пользователь или пустой Optional
     */
    Optional<AppUser> findByWho_Email(String email);

    /**
     * Быстро проверяет наличие пользователя по email
     * через связанную сущность {@code Who}.
     *
     * <p>Метод полезен там, где нужно только понять,
     * занят ли email, не загружая весь граф пользователя.</p>
     *
     * @param email email пользователя
     * @return true, если пользователь существует
     */
    boolean existsByWho_Email(String email);
}
