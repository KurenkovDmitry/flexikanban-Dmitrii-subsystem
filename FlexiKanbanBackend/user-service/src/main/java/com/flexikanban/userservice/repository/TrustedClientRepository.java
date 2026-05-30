package com.flexikanban.userservice.repository;

import com.flexikanban.userservice.model.TrustedClient;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * Репозиторий для работы с сущностью {@link TrustedClient}.
 *
 * <p>Назначение:
 * управление доверенными клиентами системы (service-to-service, frontend, партнеры),
 * которые аутентифицируются через clientId + secret.</p>
 *
 * <p>Основные задачи:
 * <ul>
 *   <li>получение списка клиентов</li>
 *   <li>подсчёт активных клиентов</li>
 *   <li>подсчёт клиентов с правом introspection</li>
 * </ul>
 * </p>
 *
 * <p>Важно:
 * TrustedClient — это security-critical сущность,
 * так как она определяет, кто может взаимодействовать с системой.</p>
 */
@Repository
public interface TrustedClientRepository extends JpaRepository<TrustedClient, String> {

    /**
     * Возвращает всех клиентов, отсортированных по дате создания (от новых к старым).
     *
     * <p>Назначение:
     * используется для админ-панели или мониторинга,
     * где важно видеть последние добавленные клиенты.</p>
     *
     * @return список клиентов, отсортированных по createdAt DESC
     */
    List<TrustedClient> findAllByOrderByCreatedAtDesc();

    /**
     * Находит клиента по его публичному идентификатору.
     *
     * <p>Технически это тот же lookup по primary key,
     * но отдельный метод делает код сервиса самодокументируемым.</p>
     *
     * @param clientId публичный идентификатор доверенного клиента
     * @return найденный клиент или пустой Optional
     */
    Optional<TrustedClient> findByClientId(String clientId);

    /**
     * Находит только активного клиента по clientId.
     *
     * <p>Метод удобен там, где неактивный клиент должен считаться
     * равносильным отсутствующему.</p>
     *
     * @param clientId публичный идентификатор доверенного клиента
     * @return найденный активный клиент или пустой Optional
     */
    Optional<TrustedClient> findByClientIdAndActiveTrue(String clientId);

    /**
     * Находит клиента, который одновременно активен
     * и имеет право на introspection.
     *
     * <p>Это минимально необходимый security-фильтр
     * для server-to-server аутентификации introspection endpoint.</p>
     *
     * @param clientId публичный идентификатор доверенного клиента
     * @return найденный клиент с правом introspection или пустой Optional
     */
    Optional<TrustedClient> findByClientIdAndActiveTrueAndAllowIntrospectionTrue(String clientId);

    /**
     * Считает количество активных клиентов.
     *
     * <p>Активный клиент — {@code active = true}.</p>
     *
     * @return количество активных клиентов
     */
    long countByActiveTrue();

    /**
     * Считает количество клиентов, которым разрешена introspection.
     *
     * <p>Introspection — возможность проверять валидность токенов.</p>
     *
     * @return количество клиентов с allowIntrospection = true
     */
    long countByAllowIntrospectionTrue();
}
