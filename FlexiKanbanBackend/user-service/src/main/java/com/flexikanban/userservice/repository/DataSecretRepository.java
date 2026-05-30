package com.flexikanban.userservice.repository;

import com.flexikanban.userservice.model.DataSecret;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

/**
 * Репозиторий для работы с сущностью {@link DataSecret}.
 *
 * <p>Назначение:
 * управление чувствительными данными пользователя, такими как:
 * <ul>
 *   <li>хэш пароля</li>
 *   <li>соль</li>
 * </ul>
 * </p>
 *
 * <p>Так как интерфейс наследуется от {@link JpaRepository},
 * доступны стандартные операции:
 * <ul>
 *   <li>save / saveAll</li>
 *   <li>findById</li>
 *   <li>delete / deleteById</li>
 *   <li>existsById</li>
 * </ul>
 * </p>
 *
 * <p>Связь:
 * используется shared primary key с {@link com.flexikanban.userservice.model.AppUser},
 * поэтому ID здесь — это ID пользователя.</p>
 */
@Repository
public interface DataSecretRepository extends JpaRepository<DataSecret, UUID> {

    /**
     * Возвращает секрет по идентификатору пользователя.
     *
     * <p>Так как здесь используется shared primary key,
     * lookup по `appUserId` технически совпадает с обычным `findById(...)`.
     * Отдельный метод добавлен только ради читаемости сервисного кода.</p>
     *
     * @param userId идентификатор пользователя
     * @return найденный секрет или пустой Optional
     */
    default Optional<DataSecret> findByAppUserId(UUID userId) {
        return findById(userId);
    }
}
