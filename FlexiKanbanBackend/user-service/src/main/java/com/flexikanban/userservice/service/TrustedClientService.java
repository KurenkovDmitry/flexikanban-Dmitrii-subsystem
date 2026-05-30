package com.flexikanban.userservice.service;

import com.flexikanban.userservice.dto.TrustedClientCreateRequest;
import com.flexikanban.userservice.dto.TrustedClientUpdateRequest;
import com.flexikanban.userservice.model.TrustedClient;
import com.flexikanban.userservice.repository.TrustedClientRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.NoSuchElementException;

/**
 * Сервис управления доверенными клиентами системы.
 *
 * <p>Под "доверенным клиентом" здесь понимается внешний или внутренний сервис,
 * которому система выдает пару:
 * <ul>
 *   <li>clientId — публичный идентификатор клиента</li>
 *   <li>clientSecret — секрет для аутентификации клиента</li>
 * </ul>
 * </p>
 *
 * <p>Типовые сценарии использования:
 * <ul>
 *   <li>создание сервисного клиента для SSO / introspection / machine-to-machine интеграции</li>
 *   <li>просмотр списка зарегистрированных клиентов</li>
 *   <li>обновление описания и флагов активности клиента</li>
 *   <li>ротация clientSecret</li>
 *   <li>удаление клиента</li>
 *   <li>проверка clientId/clientSecret для доступа к introspection endpoint</li>
 * </ul>
 * </p>
 *
 * <p>Важно:
 * <ul>
 *   <li>секрет клиента хранится не в открытом виде, а только в виде хеша</li>
 *   <li>сырой clientSecret возвращается только в момент создания или ротации</li>
 *   <li>если секрет был утерян, его нельзя "прочитать назад", можно только перевыпустить</li>
 * </ul>
 * </p>
 */
@Service
@RequiredArgsConstructor
public class TrustedClientService {

    /**
     * Префиксы технических идентификаторов trusted client.
     */
    private static final String CLIENT_ID_PREFIX = "svc_";
    private static final String CLIENT_SECRET_PREFIX = "sso_";

    /**
     * Параметры генерации trusted client credentials.
     */
    private static final int CLIENT_ID_RANDOM_BYTES = 12;
    private static final int CLIENT_SECRET_RANDOM_BYTES = 36;
    private static final int MAX_CLIENT_ID_GENERATION_ATTEMPTS = 8;

    /**
     * URL-safe Base64 encoder без padding.
     *
     * <p>Используется для генерации:
     * <ul>
     *   <li>clientId</li>
     *   <li>clientSecret</li>
     * </ul>
     * </p>
     *
     * <p>Почему именно URL-safe:
     * получаем строку без символов, которые часто неудобны
     * в URL, заголовках, конфигурациях и shell-скриптах.</p>
     */
    private static final Base64.Encoder BASE64_URL = Base64.getUrlEncoder().withoutPadding();

    /**
     * Репозиторий доверенных клиентов.
     *
     * <p>Используется для:
     * <ul>
     *   <li>поиска клиента по clientId</li>
     *   <li>проверки уникальности clientId</li>
     *   <li>сохранения новых и обновленных клиентов</li>
     *   <li>удаления клиентов</li>
     * </ul>
     * </p>
     */
    private final TrustedClientRepository trustedClientRepository;

    /**
     * Компонент для хеширования и проверки clientSecret.
     *
     * <p>Используется аналогично пользовательским паролям:
     * <ul>
     *   <li>encode(...) — для сохранения секрета</li>
     *   <li>matches(...) — для проверки секрета</li>
     * </ul>
     * </p>
     */
    private final PasswordEncoder passwordEncoder;

    /**
     * Криптографически стойкий генератор случайных чисел.
     *
     * <p>Используется при генерации:
     * <ul>
     *   <li>случайной части clientId</li>
     *   <li>случайной части clientSecret</li>
     * </ul>
     * </p>
     */
    private final SecureRandom secureRandom = new SecureRandom();

    /**
     * Создает нового доверенного клиента и выдает его сырой clientSecret.
     *
     * <p>Алгоритм:
     * <ol>
     *   <li>создается новый объект TrustedClient</li>
     *   <li>генерируется уникальный clientId</li>
     *   <li>валидируется displayName</li>
     *   <li>нормализуется description</li>
     *   <li>выставляются флаги active и allowIntrospection</li>
     *   <li>генерируется сырой clientSecret</li>
     *   <li>в БД сохраняется только хеш секрета</li>
     *   <li>фиксируется lastRotatedAt</li>
     *   <li>возвращается сохраненный клиент + сырой clientSecret</li>
     * </ol>
     * </p>
     *
     * <p>Важно:
     * сырой секрет должен быть сохранен вызывающей стороной сразу,
     * так как позже прочитать его из БД уже будет нельзя.</p>
     *
     * @param request запрос на создание клиента
     * @return обертка с сохраненным клиентом и выданным clientSecret
     */
    @Transactional(transactionManager = "transactionManager")
    public IssuedTrustedClientSecret createClient(TrustedClientCreateRequest request) {

        // Для create пустое тело запроса считаем ошибкой клиента,
        // а не пытаемся молча выводить значения по косвенным запасным правилам.
        if (request == null) {
            throw new IllegalArgumentException("request body is required");
        }

        // Выполняем раннюю DTO-валидацию до сборки сущности клиента.
        request.validateForCreate();

        // Создаем новую сущность клиента.
        TrustedClient client = new TrustedClient();

        // Генерируем уникальный публичный идентификатор клиента.
        client.setClientId(generateUniqueClientId());

        // displayName обязателен, поэтому используем строгую нормализацию/валидацию.
        client.setDisplayName(requireDisplayName(request.getDisplayName()));

        // description — необязательное поле, приводим пустые строки к null.
        client.setDescription(normalizeOptional(request.getDescription()));

        // Активность по умолчанию оставляем включенной,
        // если администратор явно не запросил иное.
        client.setActive(request.resolveActiveOrDefault());

        // Право на introspection по умолчанию НЕ выдаем.
        // Это уменьшает риск случайно создать слишком привилегированный trusted client.
        client.setAllowIntrospection(request.resolveAllowIntrospectionOrDefault());

        // Генерируем новый сырой clientSecret.
        String rawSecret = generateSecretValue();

        // Сохраняем в БД только хеш секрета, а не сам секрет.
        client.setSecretHash(passwordEncoder.encode(rawSecret));

        // Фиксируем момент последней "ротации" секрета.
        // Для нового клиента это фактически момент первичной выдачи.
        client.setLastRotatedAt(Instant.now());

        // Сохраняем клиента в БД.
        TrustedClient saved = trustedClientRepository.save(client);

        // Возвращаем клиент + сырой секрет.
        return new IssuedTrustedClientSecret(saved, rawSecret);
    }

    /**
     * Возвращает список всех доверенных клиентов, отсортированных по дате создания.
     *
     * <p>Текущая сортировка делегирована репозиторию:
     * ожидается порядок от новых к старым.</p>
     *
     * @return список доверенных клиентов
     */
    @Transactional(transactionManager = "transactionManager", readOnly = true)
    public List<TrustedClient> listClients() {
        return trustedClientRepository.findAllByOrderByCreatedAtDesc();
    }

    /**
     * Возвращает одного клиента по его clientId.
     *
     * @param clientId публичный идентификатор клиента
     * @return найденный клиент
     *
     * @throws IllegalArgumentException если clientId пустой
     * @throws NoSuchElementException если клиент не найден
     */
    @Transactional(transactionManager = "transactionManager", readOnly = true)
    public TrustedClient getClient(String clientId) {
        return requireClient(clientId);
    }

    /**
     * Обновляет изменяемые поля доверенного клиента.
     *
     * <p>Обновляются только поля, которые явно переданы в request и не равны null:
     * <ul>
     *   <li>displayName</li>
     *   <li>description</li>
     *   <li>active</li>
     *   <li>allowIntrospection</li>
     * </ul>
     * </p>
     *
     * <p>clientId и secretHash здесь не меняются.</p>
     *
     * @param clientId идентификатор клиента
     * @param request запрос на обновление
     * @return обновленный и сохраненный клиент
     */
    @Transactional(transactionManager = "transactionManager")
    public TrustedClient updateClient(String clientId, TrustedClientUpdateRequest request) {

        // Пустой request для update считаем ошибкой клиента,
        // чтобы endpoint не превращался в скрытый no-op.
        if (request == null) {
            throw new IllegalArgumentException("request body is required");
        }

        // Ранняя DTO-валидация нужна, чтобы отрезать битые patch-поля
        // ещё до изменения сущности.
        request.validateForUpdate();

        // Находим клиента или выбрасываем исключение.
        TrustedClient client = requireClient(clientId);

        // Обрабатываем только непустой request.
        if (request != null) {

            // displayName — обязательное по смыслу поле, если его решили менять.
            if (request.getDisplayName() != null) {
                client.setDisplayName(requireDisplayName(request.getDisplayName()));
            }

            // description допускает null/blank -> null.
            if (request.getDescription() != null) {
                client.setDescription(normalizeOptional(request.getDescription()));
            }

            // Меняем флаг активности, если явно передан.
            if (request.getActive() != null) {
                client.setActive(request.getActive());
            }

            // Меняем право на introspection, если явно передано.
            if (request.getAllowIntrospection() != null) {
                client.setAllowIntrospection(request.getAllowIntrospection());
            }
        }

        // Сохраняем изменения.
        return trustedClientRepository.save(client);
    }

    /**
     * Выполняет ротацию clientSecret для существующего клиента.
     *
     * <p>Что делает:
     * <ol>
     *   <li>находит клиента</li>
     *   <li>генерирует новый сырой секрет</li>
     *   <li>перехеширует и сохраняет его</li>
     *   <li>обновляет lastRotatedAt</li>
     *   <li>возвращает клиент + новый сырой секрет</li>
     * </ol>
     * </p>
     *
     * <p>Важно:
     * после ротации старый секрет перестает работать.</p>
     *
     * @param clientId идентификатор клиента
     * @return обертка с клиентом и новым clientSecret
     */
    @Transactional(transactionManager = "transactionManager")
    public IssuedTrustedClientSecret rotateSecret(String clientId) {

        // Находим клиента.
        TrustedClient client = requireClient(clientId);

        // Генерируем новый сырой секрет.
        String rawSecret = generateSecretValue();

        // Пересчитываем и сохраняем новый хеш.
        client.setSecretHash(passwordEncoder.encode(rawSecret));

        // Фиксируем время ротации.
        client.setLastRotatedAt(Instant.now());

        // Сохраняем клиента.
        TrustedClient saved = trustedClientRepository.save(client);

        // Возвращаем новый сырой секрет только один раз.
        return new IssuedTrustedClientSecret(saved, rawSecret);
    }

    /**
     * Удаляет доверенного клиента.
     *
     * @param clientId идентификатор клиента
     */
    @Transactional(transactionManager = "transactionManager")
    public void deleteClient(String clientId) {

        // Находим клиента, чтобы убедиться, что он существует.
        TrustedClient client = requireClient(clientId);

        // Удаляем клиента из БД.
        trustedClientRepository.delete(client);
    }

    /**
     * Аутентифицирует доверенного клиента для доступа к introspection.
     *
     * <p>Алгоритм:
     * <ol>
     *   <li>валидирует clientId и clientSecret</li>
     *   <li>ищет клиента по clientId</li>
     *   <li>проверяет, что клиент существует</li>
     *   <li>проверяет, что клиент активен</li>
     *   <li>проверяет, что клиенту разрешен introspection</li>
     *   <li>сравнивает переданный secret с сохраненным хешем</li>
     *   <li>при успехе обновляет lastUsedAt</li>
     * </ol>
     * </p>
     *
     * <p>Возвращает boolean, а не исключение, что удобно для сценария
     * "доступ разрешен / доступ запрещен" без раскрытия лишних деталей.</p>
     *
     * @param clientId публичный идентификатор клиента
     * @param clientSecret сырой секрет клиента
     * @return true, если аутентификация успешна; false в противном случае
     */
    @Transactional(transactionManager = "transactionManager")
    public boolean authenticateForIntrospection(String clientId, String clientSecret) {

        // Нормализуем и валидируем clientId.
        String normalizedId = normalizeRequired(clientId, "client_id is required");

        // Нормализуем и валидируем clientSecret.
        String normalizedSecret = normalizeRequired(clientSecret, "client_secret is required");

        // Репозиторий сразу отсекает:
        // 1) несуществующих клиентов,
        // 2) неактивных клиентов,
        // 3) клиентов без права introspection.
        TrustedClient client = trustedClientRepository
                .findByClientIdAndActiveTrueAndAllowIntrospectionTrue(normalizedId)
                .orElse(null);

        // Если клиент не прошел базовый security-фильтр репозитория — сразу false.
        if (client == null) {
            return false;
        }

        // Проверяем секрет по хешу.
        if (!passwordEncoder.matches(normalizedSecret, client.getSecretHash())) {
            return false;
        }

        // При успешной аутентификации обновляем время последнего использования.
        client.setLastUsedAt(Instant.now());
        trustedClientRepository.save(client);

        return true;
    }

    /**
     * Находит клиента по clientId и гарантирует, что он существует.
     *
     * @param clientId идентификатор клиента
     * @return найденный клиент
     *
     * @throws IllegalArgumentException если clientId пустой
     * @throws NoSuchElementException если клиент не найден
     */
    private TrustedClient requireClient(String clientId) {

        // Валидируем и нормализуем входной clientId.
        String normalizedId = normalizeRequired(clientId, "clientId is required");

        // Ищем клиента и, если не нашли, выбрасываем понятное исключение.
        return trustedClientRepository.findByClientId(normalizedId)
                .orElseThrow(() -> new NoSuchElementException("SSO client not found"));
    }

    /**
     * Требует обязательное непустое значение displayName.
     *
     * @param displayName отображаемое имя клиента
     * @return нормализованное непустое имя
     */
    private String requireDisplayName(String displayName) {
        return normalizeRequired(displayName, "displayName is required");
    }

    /**
     * Нормализует обязательное строковое значение.
     *
     * <p>Логика:
     * <ul>
     *   <li>обрезает пробелы по краям</li>
     *   <li>пустую строку превращает в ошибку</li>
     * </ul>
     * </p>
     *
     * @param value входное значение
     * @param message текст исключения при отсутствии значения
     * @return нормализованная непустая строка
     *
     * @throws IllegalArgumentException если значение отсутствует
     */
    private String normalizeRequired(String value, String message) {

        // Сначала применяем общую мягкую нормализацию.
        String normalized = normalizeOptional(value);

        // Если после нормализации значения нет — это ошибка.
        if (normalized == null || normalized.isBlank()) {
            throw new IllegalArgumentException(message);
        }

        return normalized;
    }

    /**
     * Нормализует необязательное строковое значение.
     *
     * <p>Логика:
     * <ul>
     *   <li>null остается null</li>
     *   <li>trim убирает пробелы по краям</li>
     *   <li>пустая строка после trim превращается в null</li>
     * </ul>
     * </p>
     *
     * @param value входное значение
     * @return нормализованная строка или null
     */
    private String normalizeOptional(String value) {

        // Если значение отсутствует — возвращаем null.
        if (value == null) {
            return null;
        }

        // Убираем пробелы по краям.
        String normalized = value.trim();

        // Пустую строку не храним, а приводим к null.
        return normalized.isEmpty() ? null : normalized;
    }

    /**
     * Генерирует уникальный clientId.
     *
     * <p>Формат:
     * <pre>svc_&lt;случайная-строка&gt;</pre>
     * </p>
     *
     * <p>Логика:
     * пробуем до 8 раз сгенерировать candidate и проверяем,
     * что такого clientId еще нет в БД.</p>
     *
     * @return уникальный clientId
     *
     * @throws IllegalStateException если за несколько попыток не удалось подобрать уникальный id
     */
    private String generateUniqueClientId() {

        // Ограниченное число попыток генерации.
        for (int attempt = 0; attempt < MAX_CLIENT_ID_GENERATION_ATTEMPTS; attempt++) {

            // Формируем candidate с сервисным префиксом.
            String candidate = CLIENT_ID_PREFIX + randomToken(CLIENT_ID_RANDOM_BYTES);

            // Проверяем уникальность в БД.
            if (!trustedClientRepository.existsById(candidate)) {
                return candidate;
            }
        }

        // Теоретически маловероятный, но корректно обработанный сценарий.
        throw new IllegalStateException("Could not generate unique SSO client id");
    }

    /**
     * Генерирует новый clientSecret.
     *
     * <p>Формат:
     * <pre>sso_&lt;случайная-строка&gt;</pre>
     * </p>
     *
     * <p>Префикс полезен для:
     * <ul>
     *   <li>визуального отличия секрета от других токенов/идентификаторов</li>
     *   <li>упрощения диагностики и администрирования</li>
     * </ul>
     * </p>
     *
     * @return новый сырой секрет клиента
     */
    private String generateSecretValue() {
        return CLIENT_SECRET_PREFIX + randomToken(CLIENT_SECRET_RANDOM_BYTES);
    }

    /**
     * Генерирует случайную URL-safe строку из заданного количества случайных байт.
     *
     * @param bytesLength количество случайных байт до Base64-кодирования
     * @return случайная строка
     */
    private String randomToken(int bytesLength) {

        // Подготавливаем массив случайных байт нужной длины.
        byte[] bytes = new byte[bytesLength];

        // Заполняем массив криптографически стойкими случайными значениями.
        secureRandom.nextBytes(bytes);

        // Кодируем результат в URL-safe Base64 без padding.
        return BASE64_URL.encodeToString(bytes);
    }

    /**
     * Результат выдачи clientSecret клиенту.
     *
     * <p>Используется в методах:
     * <ul>
     *   <li>createClient(...)</li>
     *   <li>rotateSecret(...)</li>
     * </ul>
     * </p>
     *
     * <p>Содержит:
     * <ul>
     *   <li>client — сохраненную сущность клиента</li>
     *   <li>clientSecret — сырой секрет, который нужно показать/сохранить один раз</li>
     * </ul>
     * </p>
     *
     * @param client сохраненный доверенный клиент
     * @param clientSecret выданный сырой секрет клиента
     */
    public record IssuedTrustedClientSecret(TrustedClient client, String clientSecret) {}
}
