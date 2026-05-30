package com.flexikanban.userservice.repository;

import com.flexikanban.userservice.model.Roles;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

/**
 * Репозиторий для работы с сущностью {@link Roles}.
 *
 * <p>Назначение:
 * управление ролями и правами пользователя, которые хранятся в JSON (jsonb).</p>
 *
 * <p>Основные задачи:
 * <ul>
 *   <li>сохранение ролей пользователя</li>
 *   <li>получение ролей по id пользователя</li>
 *   <li>обновление набора ролей</li>
 * </ul>
 * </p>
 *
 * <p>Особенности:
 * <ul>
 *   <li>используется shared primary key с AppUser</li>
 *   <li>ID = ID пользователя</li>
 *   <li>данные ролей хранятся в jsonb (Map<String, Object>)</li>
 * </ul>
 * </p>
 *
 * <p>Так как интерфейс наследуется от {@link JpaRepository},
 * доступны стандартные методы:
 * <ul>
 *   <li>save / saveAll</li>
 *   <li>findById</li>
 *   <li>delete / deleteById</li>
 *   <li>existsById</li>
 * </ul>
 * </p>
 */
@Repository
public interface RolesRepository extends JpaRepository<Roles, UUID> {

    /**
     * Возвращает роли по идентификатору пользователя.
     *
     * <p>Так как используется shared primary key,
     * этот метод логически читает "роли пользователя",
     * хотя технически обращается к тому же ключу, что и `findById(...)`.</p>
     *
     * @param userId идентификатор пользователя
     * @return роли пользователя или пустой Optional
     */
    default Optional<Roles> findByAppUserId(UUID userId) {
        return findById(userId);
    }
}
