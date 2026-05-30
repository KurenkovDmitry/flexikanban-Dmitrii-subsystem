package com.flexikanban.userservice.service;

import com.flexikanban.userservice.email.EmailServiceClient;
import com.flexikanban.userservice.email.EmailTemplates;
import com.flexikanban.userservice.dto.RegisterRequest;
import com.flexikanban.userservice.model.*;
import com.flexikanban.userservice.outbox.OutboxAggregateType;
import com.flexikanban.userservice.outbox.OutboxEventType;
import com.flexikanban.userservice.outbox.OutboxService;
import com.flexikanban.userservice.repository.*;
import com.flexikanban.userservice.validation.UserValidator;
import com.flexikanban.userservice.security.EmailNotConfirmedException;
import com.flexikanban.userservice.security.OpaqueTokenSupport;
import com.flexikanban.userservice.security.UserSecurityPrincipal;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.UriComponentsBuilder;

import java.time.LocalDateTime;
import java.util.*;

/**
 * Сервисный класс для работы с пользователями системы.
 *
 * <p>Этот класс является центральной бизнес-логикой пользовательского модуля и отвечает за:</p>
 * <ul>
 *   <li>регистрацию новых пользователей;</li>
 *   <li>подтверждение email через токен;</li>
 *   <li>назначение и отзыв административной роли;</li>
 *   <li>получение списка администраторов;</li>
 *   <li>загрузку пользователя для Spring Security во время аутентификации;</li>
 *   <li>восстановление пароля.</li>
 * </ul>
 *
 * <p>Также класс реализует интерфейс {@link UserDetailsService}, чтобы Spring Security
 * мог запрашивать пользователя по email во время процесса входа в систему.</p>
 *
 * <p>Важно понимать:</p>
 * <ul>
 *   <li>{@link AppUser} — основная сущность пользователя;</li>
 *   <li>{@link Who} — содержит идентификационные данные пользователя, в частности email;</li>
 *   <li>{@link DataSecret} — содержит чувствительные данные, например пароль;</li>
 *   <li>{@link Roles} — содержит роли пользователя;</li>
 *   <li>{@link ConfirmationToken} — хранит токен подтверждения регистрации.</li>
 * </ul>
 *
 * <p>Класс работает в связке с репозиториями, email-клиентом, сервисом паролей
 * и outbox-механизмом для фиксации событий изменений пользователя.</p>
 */
@Service
public class UserService implements UserDetailsService {

    /**
     * Ключ списка ролей внутри json-структуры Roles.
     */
    private static final String ROLES_FIELD = "roles";

    /**
     * Базовая роль пользователя.
     */
    private static final String DEFAULT_ROLE = "USER";

    /**
     * Срок жизни confirmation token в минутах.
     */
    private static final long CONFIRMATION_TOKEN_TTL_MINUTES = 15L;

    /**
     * Репозиторий для работы с основной сущностью пользователя.
     *
     * <p>Используется для сохранения, удаления и обновления объекта {@link AppUser}.</p>
     */
    private final AppUserRepository appUserRepository;

    /**
     * Репозиторий для работы с секретными пользовательскими данными.
     *
     * <p>Нужен в первую очередь при обновлении пароля и работе с {@link DataSecret}.</p>
     */
    private final DataSecretRepository dataSecretRepository;

    /**
     * Репозиторий для доступа к идентификационным данным пользователя.
     *
     * <p>Через него выполняется поиск пользователя по email.</p>
     */
    private final WhoRepository whoRepository;

    /**
     * Репозиторий для хранения и изменения ролей пользователя.
     *
     * <p>Используется, например, при выдаче и отзыве роли ADMIN.</p>
     */
    private final RolesRepository rolesRepository;

    /**
     * Репозиторий токенов подтверждения регистрации.
     *
     * <p>Через него сервис получает токен и сохраняет факт его подтверждения.</p>
     */
    private final ConfirmationTokenRepository confirmationTokenRepository;

    /**
     * Клиент для отправки email-сообщений через внешний email-сервис.
     *
     * <p>Используется для:</p>
     * <ul>
     *   <li>отправки письма с подтверждением регистрации;</li>
     *   <li>отправки временного пароля при восстановлении доступа.</li>
     * </ul>
     */
    private final EmailServiceClient emailServiceClient;

    /**
     * Сервис для работы с паролями.
     *
     * <p>Отвечает за установку нового постоянного пароля,
     * генерацию временного пароля и его сохранение в безопасном виде.</p>
     */
    private final PasswordService passwordService;

    /**
     * Сервис outbox-механизма.
     *
     * <p>Через него фиксируются события создания и обновления пользователя.
     * Это полезно для интеграции с другими сервисами и асинхронной обработки изменений.</p>
     */
    private final OutboxService outboxService;

    /**
     * Базовый публичный URL, на который будет строиться ссылка подтверждения email.
     *
     * <p>Значение подставляется из конфигурации приложения.</p>
     */
    private final String confirmPublicBaseUrl;

    /**
     * Конструктор сервиса с внедрением всех зависимостей.
     *
     * <p>Spring автоматически создает экземпляр этого класса и передает в него
     * все необходимые зависимости из контекста приложения.</p>
     *
     * @param appUserRepository репозиторий основной сущности пользователя
     * @param dataSecretRepository репозиторий секретных данных пользователя
     * @param whoRepository репозиторий идентификационных данных пользователя
     * @param rolesRepository репозиторий ролей пользователя
     * @param confirmationTokenRepository репозиторий токенов подтверждения
     * @param emailServiceClient клиент email-сервиса
     * @param passwordService сервис работы с паролями
     * @param outboxService сервис записи событий в outbox
     * @param confirmPublicBaseUrl базовый URL для построения публичной ссылки подтверждения
     */
    @Autowired
    public UserService(AppUserRepository appUserRepository, DataSecretRepository dataSecretRepository,
                       WhoRepository whoRepository, RolesRepository rolesRepository,
                       ConfirmationTokenRepository confirmationTokenRepository,
                       EmailServiceClient emailServiceClient, PasswordService passwordService,
                       OutboxService outboxService,
                       @Value("${user.confirm.public-base-url:http://localhost:8080}") String confirmPublicBaseUrl) {
        this.appUserRepository = appUserRepository;
        this.dataSecretRepository = dataSecretRepository;
        this.whoRepository = whoRepository;
        this.rolesRepository = rolesRepository;
        this.confirmationTokenRepository = confirmationTokenRepository;
        this.emailServiceClient = emailServiceClient;
        this.passwordService = passwordService;
        this.outboxService = outboxService;
        this.confirmPublicBaseUrl = confirmPublicBaseUrl;
    }

    /**
     * Возвращает репозиторий сущности {@link Who}.
     *
     * <p>Метод выглядит как технический/вспомогательный геттер.
     * Обычно такие методы в сервисах не нужны, если только внешний код
     * не использует этот сервис как "точку доступа" к репозиторию.</p>
     *
     * @return репозиторий {@link WhoRepository}
     */
    public WhoRepository getWhoRepository() {
        return whoRepository;
    }

    /**
     * Выдает пользователю роль ADMIN по email.
     *
     * <p>Алгоритм работы:</p>
     * <ol>
     *   <li>валидирует email;</li>
     *   <li>ищет пользователя по email;</li>
     *   <li>убеждается, что у пользователя есть сущность ролей;</li>
     *   <li>нормализует текущий набор ролей;</li>
     *   <li>добавляет ADMIN, если роли еще не было;</li>
     *   <li>сохраняет обновленный набор ролей;</li>
     *   <li>возвращает структуру-ответ с результатом операции.</li>
     * </ol>
     *
     * @param email email пользователя, которому нужно выдать роль администратора
     * @return карта с данными пользователя, обновленным списком ролей, флагом выдачи и сообщением
     * @throws NoSuchElementException если пользователь с таким email не найден
     */
    @Transactional(transactionManager = "transactionManager")
    public Map<String, Object> grantAdminRoleByEmail(String email) {

        String normalizedEmail = normalizeAndValidateEmail(email);

        // Валидируем формат email до обращения в базу данных.
        // Ищем пользователя по email. Если запись не найдена — выбрасываем исключение.
        Who who = whoRepository.findByEmail(normalizedEmail)
                .orElseThrow(() -> new NoSuchElementException("Пользователь не найден"));
        AppUser appUser = who.getAppUser();

        // Получаем или создаем сущность ролей для пользователя.
        Roles roles = ensureRolesEntity(appUser);

        // Создаем изменяемую копию карты ролей.
        Map<String, Object> roleMap = normalizeRoleMap(roles.getAppUserRole());

        // Преобразуем содержимое карты в упорядоченное множество строк ролей.
        LinkedHashSet<String> normalizedRoles = normalizeRoles(roleMap);

        // Пытаемся добавить роль ADMIN. Метод add вернет true, если роль была добавлена впервые.
        boolean granted = normalizedRoles.add("ADMIN");

        // Сохраняем роли обратно в базу.
        List<String> updatedRoles = persistRoles(roles, roleMap, normalizedRoles);

        // Формируем ответ для внешнего слоя.
        Map<String, Object> response = buildRoleResponse(appUser, normalizedEmail, updatedRoles);
        response.put("granted", granted);
        response.put("message", granted ? "Роль ADMIN выдана" : "Роль ADMIN уже была назначена");
        return response;
    }

    /**
     * Отзывает у пользователя роль ADMIN по email.
     *
     * <p>Алгоритм почти аналогичен выдаче роли, но вместо добавления выполняется удаление.</p>
     *
     * @param email email пользователя, у которого нужно отозвать административную роль
     * @return карта с данными пользователя, обновленным списком ролей, флагом отзыва и сообщением
     * @throws NoSuchElementException если пользователь с таким email не найден
     */
    @Transactional(transactionManager = "transactionManager")
    public Map<String, Object> revokeAdminRoleByEmail(String email) {

        String normalizedEmail = normalizeAndValidateEmail(email);

        // Ищем пользователя.
        Who who = whoRepository.findByEmail(normalizedEmail)
                .orElseThrow(() -> new NoSuchElementException("Пользователь не найден"));
        AppUser appUser = who.getAppUser();

        // Получаем или создаем сущность ролей.
        Roles roles = ensureRolesEntity(appUser);

        // Получаем текущую карту ролей в изменяемом виде.
        Map<String, Object> roleMap = normalizeRoleMap(roles.getAppUserRole());

        // Нормализуем роли.
        LinkedHashSet<String> normalizedRoles = normalizeRoles(roleMap);

        // Пытаемся удалить ADMIN. Метод remove вернет true, если роль реально присутствовала.
        boolean revoked = normalizedRoles.remove("ADMIN");

        // Сохраняем результат.
        List<String> updatedRoles = persistRoles(roles, roleMap, normalizedRoles);

        // Формируем и возвращаем ответ.
        Map<String, Object> response = buildRoleResponse(appUser, normalizedEmail, updatedRoles);
        response.put("revoked", revoked);
        response.put("message", revoked ? "Роль ADMIN отозвана" : "Роль ADMIN не была назначена");
        return response;
    }

    /**
     * Возвращает список всех пользователей, у которых есть роль ADMIN.
     *
     * <p>Метод читает всех пользователей из таблицы {@link Who},
     * затем последовательно проверяет наличие у каждого роли ADMIN.</p>
     *
     * <p>На выходе формируется объект с двумя полями:</p>
     * <ul>
     *   <li>{@code total} — количество найденных администраторов;</li>
     *   <li>{@code admins} — список администраторов с их данными.</li>
     * </ul>
     *
     * @return карта с количеством и списком администраторов
     */
    @Transactional(transactionManager = "transactionManager", readOnly = true)
    public Map<String, Object> listAdmins() {

        // Здесь будем накапливать итоговый список администраторов.
        List<Map<String, Object>> admins = new ArrayList<>();

        // Перебираем всех пользователей с привязкой Who.
        for (Who who : whoRepository.findAll()) {

            // Защитная проверка от неполных или неконсистентных данных.
            if (who == null || who.getAppUser() == null) {
                continue;
            }

            // Берем email и пропускаем записи без email.
            String email = who.getEmail();
            if (email == null || email.isBlank()) {
                continue;
            }

            // Получаем пользователя и его роли.
            AppUser appUser = who.getAppUser();
            Roles roles = appUser.getRoles();
            Map<String, Object> roleMap = roles != null ? roles.getAppUserRole() : null;

            // Нормализуем набор ролей.
            LinkedHashSet<String> normalizedRoles = normalizeRoles(roleMap);

            // Оставляем только тех, у кого есть ADMIN.
            if (!normalizedRoles.contains("ADMIN")) {
                continue;
            }

            // Формируем элемент результата.
            Map<String, Object> item = buildRoleResponse(appUser, email, new ArrayList<>(normalizedRoles));
            admins.add(item);
        }

        // Сортируем список по email для стабильного и предсказуемого результата.
        admins.sort(Comparator.comparing(item -> String.valueOf(item.get("email")), String.CASE_INSENSITIVE_ORDER));

        // Собираем ответ.
        Map<String, Object> response = new HashMap<>();
        response.put("total", admins.size());
        response.put("admins", admins);
        return response;
    }

    /**
     * Возвращает существующую сущность ролей пользователя или создает новую.
     *
     * <p>Этот метод нужен для защиты от ситуации, когда у пользователя
     * по какой-то причине отсутствует связанная сущность {@link Roles}.</p>
     *
     * @param appUser пользователь, для которого нужна сущность ролей
     * @return существующая или новая сущность ролей
     */
    private Roles ensureRolesEntity(AppUser appUser) {

        // Получаем уже существующие роли пользователя.
        Roles roles = appUser.getRoles();

        // Если сущность ролей отсутствует — создаем новую и связываем с пользователем.
        if (roles == null) {
            roles = new Roles();
            roles.setAppUser(appUser);
            appUser.setRoles(roles);
        }
        return roles;
    }

    /**
     * Нормализует карту ролей, возвращая изменяемую копию.
     *
     * <p>Это важно потому, что исходная карта может быть неизменяемой</p>
     *
     * @param roleMap исходная карта ролей
     * @return изменяемая карта ролей; если входной аргумент null, возвращается пустая карта
     */
    private Map<String, Object> normalizeRoleMap(Map<String, Object> roleMap) {
        if (roleMap == null) {
            return new HashMap<>();
        }
        return new HashMap<>(roleMap);
    }

    /**
     * Преобразует произвольное содержимое карты ролей в нормализованное множество строк ролей.
     *
     * <p>Метод поддерживает два формата:</p>
     * <ul>
     *   <li>когда в ключе {@code roles} лежит коллекция значений;</li>
     *   <li>когда в ключе {@code roles} лежит одиночное значение.</li>
     * </ul>
     *
     * <p>Каждая роль приводится к верхнему регистру,
     * а префикс {@code ROLE_} при наличии удаляется.</p>
     *
     * @param roleMap карта ролей
     * @return упорядоченное множество нормализованных ролей без дублей
     */
    private LinkedHashSet<String> normalizeRoles(Map<String, Object> roleMap) {

        // Используем LinkedHashSet, чтобы:
        // 1) убрать дубли;
        // 2) сохранить порядок добавления ролей.
        LinkedHashSet<String> normalizedRoles = new LinkedHashSet<>();

        // Если карты нет — возвращаем пустой набор.
        if (roleMap == null) {
            return normalizedRoles;
        }

        // Читаем содержимое ключа "roles".
        Object value = roleMap.get(ROLES_FIELD);

        // Если там коллекция — нормализуем каждый элемент.
        if (value instanceof Collection<?> collection) {
            for (Object item : collection) {
                normalizeRoleValue(item).ifPresent(normalizedRoles::add);
            }
        } else {

            // Если значение одиночное — нормализуем его как одну роль.
            normalizeRoleValue(value).ifPresent(normalizedRoles::add);
        }

        return normalizedRoles;
    }

    /**
     * Нормализует одно значение роли.
     *
     * @param roleValue исходное значение роли в произвольном формате
     * @return {@link Optional} с нормализованной ролью или пустой Optional, если роль некорректна
     */
    private Optional<String> normalizeRoleValue(Object roleValue) {

        // Null не может быть корректной ролью.
        if (roleValue == null) {
            return Optional.empty();
        }

        // Приводим значение к строке, убираем пробелы и делаем верхний регистр.
        String role = roleValue.toString().trim().toUpperCase(Locale.ROOT);

        // Если используется формат Spring Security ROLE_XXX, убираем префикс.
        if (role.startsWith("ROLE_")) {
            role = role.substring(5);
        }

        // После нормализации строка не должна быть пустой.
        if (role.isEmpty()) {
            return Optional.empty();
        }

        return Optional.of(role);
    }

    /**
     * Сохраняет обновленный набор ролей в сущность {@link Roles} и в базу данных.
     *
     * <p>Если после всех изменений набор ролей оказался пустым,
     * пользователю автоматически назначается роль USER.</p>
     *
     * @param roles сущность ролей пользователя
     * @param roleMap изменяемая карта ролей
     * @param normalizedRoles нормализованный набор ролей
     * @return итоговый список ролей, который был сохранен
     */
    private List<String> persistRoles(Roles roles, Map<String, Object> roleMap, LinkedHashSet<String> normalizedRoles) {

        // Система не должна оставлять пользователя совсем без ролей.
        if (normalizedRoles.isEmpty()) {
            normalizedRoles.add(DEFAULT_ROLE);
        }

        // Превращаем множество в список для сериализации/сохранения.
        List<String> updatedRoles = new ArrayList<>(normalizedRoles);

        // Записываем список в карту ролей.
        roleMap.put(ROLES_FIELD, updatedRoles);

        // Устанавливаем карту в сущность и сохраняем.
        roles.setAppUserRole(roleMap);
        rolesRepository.save(roles);

        return updatedRoles;
    }

    /**
     * Формирует стандартный ответ с данными пользователя и его ролями.
     *
     * <p>Этот метод используется в нескольких местах, чтобы не дублировать
     * одинаковую логику построения ответа.</p>
     *
     * @param appUser сущность пользователя
     * @param email email пользователя
     * @param roles список ролей пользователя
     * @return карта с user_id, email и roles
     */
    private Map<String, Object> buildRoleResponse(AppUser appUser, String email, List<String> roles) {
        Map<String, Object> response = new HashMap<>();
        response.put("user_id", appUser.getId());
        response.put("email", email == null ? "" : email.trim().toLowerCase(Locale.ROOT));
        response.put("roles", roles);
        return response;
    }

    // ============================
    // Регистрация
    // ============================

    /**
     * Регистрирует нового пользователя в системе.
     *
     * <p>Полный сценарий регистрации:</p>
     * <ol>
     *   <li>валидация email;</li>
     *   <li>удаление старой неподтвержденной учетной записи с тем же email, если такая есть;</li>
     *   <li>создание нового объекта пользователя;</li>
     *   <li>добавление email-сущности {@link Who};</li>
     *   <li>валидация нового пользователя;</li>
     *   <li>установка пароля;</li>
     *   <li>добавление роли USER;</li>
     *   <li>создание токена подтверждения;</li>
     *   <li>сохранение пользователя;</li>
     *   <li>запись события создания в outbox;</li>
     *   <li>отправка письма с подтверждением регистрации.</li>
     * </ol>
     *
     * @param request DTO с данными регистрации: имя, email, пароль
     */
    @Transactional(transactionManager = "transactionManager")
    public void register(RegisterRequest request) {

        // DTO регистрации обязателен, иначе дальнейшая логика не имеет смысла.
        if (request == null) {
            throw new IllegalArgumentException("Тело запроса регистрации обязательно");
        }

        // Выполняем раннюю DTO-валидацию, чтобы не размазывать базовые проверки
        // по нескольким разным шагам регистрации.
        request.validateForRegistration();

        // Сначала нормализуем и валидируем email.
        String normalizedEmail = normalizeAndValidateEmail(request.getEmail());

        // Если существует неподтвержденный пользователь с таким email, удаляем его.
        // Это позволяет зарегистрироваться повторно, если ранее подтверждение не было завершено.
        removeIfUnconfirmedUserExists(normalizedEmail);

        // Создаем новый объект пользователя со стартовыми флагами.
        AppUser appUser = buildNewUser(request);

        // Добавляем сущность Who с email до основной валидации пользователя.
        addWhoEntity(appUser, normalizedEmail);

        // Теперь у appUser уже есть email, и валидация нового пользователя будет корректной.
        UserValidator.validateNewUser(appUser);

        // Устанавливаем новый пароль через отдельный сервис.
        passwordService.setNewPassword(appUser, request.getPassword());

        // Назначаем базовую роль USER.
        addRolesEntity(appUser);

        // Создаем токен подтверждения регистрации.
        addConfirmationToken(appUser);

        // Сохраняем весь граф связанных сущностей.
        appUserRepository.save(appUser);

        // Фиксируем создание пользователя в outbox.
        outboxService.saveEvent(
                OutboxAggregateType.USER,
                appUser.getId().toString(),
                OutboxEventType.CREATED,
                appUser,
                null
        );

        // Отправляем письмо со ссылкой подтверждения.
        sendRegistrationEmail(normalizedEmail, request.getName(), appUser.getConfirmationToken().getToken());
    }

    /**
     * Удаляет существующего пользователя, если он найден по email и еще не подтвердил регистрацию.
     *
     * <p>Если пользователь уже подтвердил email, регистрация с тем же email запрещается.</p>
     *
     * @param email email, по которому выполняется проверка
     * @throws IllegalStateException если email уже занят подтвержденным пользователем
     */
    private void removeIfUnconfirmedUserExists(String email) {
        whoRepository.findByEmail(email).ifPresent(existingWho -> {
            AppUser existingUser = existingWho.getAppUser();
            ConfirmationToken token = existingUser.getConfirmationToken();

            // Если токен подтвержден, значит email уже полноценно занят.
            if (token != null && token.getConfirmedAt() != null) {
                throw new IllegalStateException("Email занят");
            }

            // Если пользователь не завершил подтверждение — удаляем его, чтобы освободить email.
            appUserRepository.delete(existingUser);
        });
    }

    /**
     * Создает новую сущность пользователя со стартовыми значениями.
     *
     * <p>На этом этапе создается только базовый объект пользователя и связанный
     * объект {@link DataSecret}, но еще не добавляются email, роли и токен подтверждения.</p>
     *
     * @param request DTO с регистрационными данными
     * @return новый объект {@link AppUser}
     */
    private AppUser buildNewUser(RegisterRequest request) {
        AppUser appUser = new AppUser();
        appUser.setName(request.getName());

        // Новый пользователь до подтверждения email считается заблокированным и неактивным.
        appUser.setLocked(true);
        appUser.setEnable(false);

        // Бизнес-флаги по умолчанию.
        appUser.setEndedGame(false);
        appUser.setSafeMode(false);
        appUser.setMarketingNewsletterSubscribed(false);

        // Инициализируем DataSecret, чтобы позже туда безопасно записать пароль.
        DataSecret secret = new DataSecret();
        secret.setAppUser(appUser);
        appUser.setDataSecret(secret);

        return appUser;
    }

    /**
     * Создает и связывает с пользователем сущность {@link Who}, содержащую email.
     *
     * @param appUser пользователь
     * @param email email пользователя
     */
    private void addWhoEntity(AppUser appUser, String email) {
        Who who = new Who();
        who.setEmail(email);
        who.setAppUser(appUser);
        appUser.setWho(who);
    }

    /**
     * Создает и связывает с пользователем начальную сущность ролей.
     *
     * <p>По умолчанию каждому новому пользователю назначается роль USER.</p>
     *
     * @param appUser пользователь, которому нужно назначить базовую роль
     */
    private void addRolesEntity(AppUser appUser) {
        Roles roles = new Roles();
        roles.setAppUserRole(Map.of(ROLES_FIELD, List.of(DEFAULT_ROLE)));
        roles.setAppUser(appUser);
        appUser.setRoles(roles);
    }

    /**
     * Генерирует токен подтверждения регистрации и связывает его с пользователем.
     *
     * <p>Токен живет 15 минут от момента создания.</p>
     *
     * @param appUser пользователь, для которого создается токен
     */
    private void addConfirmationToken(AppUser appUser) {

        // Один раз фиксируем "сейчас",
        // чтобы createdAt и expiresAt не расходились даже на микроскопические доли секунды.
        LocalDateTime now = LocalDateTime.now();

        // Генерируем криптографически случайный токен,
        // который безопасно вставлять в email-ссылку и хранить в БД только в виде hash.
        String token = OpaqueTokenSupport.generateUrlSafeToken(OpaqueTokenSupport.DEFAULT_TOKEN_BYTE_LENGTH);

        // Создаем сущность токена.
        ConfirmationToken confirmationToken = new ConfirmationToken();
        confirmationToken.setToken(token);
        confirmationToken.setCreatedAt(now);
        confirmationToken.setExpiresAt(now.plusMinutes(CONFIRMATION_TOKEN_TTL_MINUTES));
        confirmationToken.setAppUser(appUser);

        // Привязываем токен к пользователю.
        appUser.setConfirmationToken(confirmationToken);
    }

    /**
     * Отправляет письмо подтверждения регистрации.
     *
     * <p>Метод строит публичную ссылку подтверждения на основе базового URL из конфигурации,
     * добавляя путь и query-параметр с токеном.</p>
     *
     * @param email адрес получателя
     * @param name имя пользователя для персонализации письма
     * @param token токен подтверждения
     */
    private void sendRegistrationEmail(String email, String name, String token) {

        // Формируем ссылку подтверждения вида:
        // <base-url>/api/users/confirm?token=<token>
        String link = UriComponentsBuilder.fromUriString(confirmPublicBaseUrl)
                .path("/api/users/confirm")
                .queryParam("token", token)
                .build()
                .toUriString();

        // Отправляем email через внешний клиент.
        emailServiceClient.sendEmail(
                email,
                "Подтверждение регистрации",
                EmailTemplates.registrationConfirmation(name, link)
        );
    }

    // ============================
    // Подтверждение токена
    // ============================

    /**
     * Подтверждает токен регистрации.
     *
     * <p>Сценарий:</p>
     * <ol>
     *   <li>поиск токена;</li>
     *   <li>проверка, что он еще действителен и не был подтвержден ранее;</li>
     *   <li>активация пользователя.</li>
     * </ol>
     *
     * @param token строковое значение токена
     */
    @Transactional(transactionManager = "transactionManager")
    public void confirmToken(String token) {
        ConfirmationToken confirmationToken = findToken(token);
        validateToken(confirmationToken);
        activateUser(confirmationToken);
    }

    /**
     * Ищет токен подтверждения в базе данных.
     *
     * @param token строковое значение токена
     * @return сущность {@link ConfirmationToken}
     * @throws IllegalStateException если токен не найден
     */
    private ConfirmationToken findToken(String token) {
        String normalizedToken = normalizePresentedConfirmationToken(token);

        // Репозиторий сам инкапсулирует dual-read:
        // сначала по hash для новых токенов, затем через legacy fallback для старых ссылок.
        return confirmationTokenRepository.findByToken(normalizedToken)
                .orElseThrow(() -> new IllegalStateException("Токен не найден"));
    }

    /**
     * Проверяет токен на валидность.
     *
     * <p>Проверяются два критичных условия:</p>
     * <ul>
     *   <li>токен не должен быть уже подтвержден;</li>
     *   <li>токен не должен быть просрочен.</li>
     * </ul>
     *
     * <p>Если токен просрочен, пользователь принудительно блокируется.</p>
     *
     * @param token сущность токена
     * @throws IllegalStateException если токен уже подтвержден или истек
     */
    private void validateToken(ConfirmationToken token) {

        // Повторное подтверждение одного и того же токена запрещено.
        if (token.getConfirmedAt() != null) {
            throw new IllegalStateException("Токен уже подтверждён");
        }

        // Если срок жизни токена истек, пользователя блокируем и просим зарегистрироваться заново.
        if (token.getExpiresAt().isBefore(LocalDateTime.now())) {
            AppUser appUser = token.getAppUser();
            appUser.setLocked(true);
            appUserRepository.save(appUser);
            throw new IllegalStateException("Токен истёк, зарегистрируйтесь заново");
        }
    }

    /**
     * Активирует пользователя после успешного подтверждения токена.
     *
     * <p>Делает следующее:</p>
     * <ol>
     *   <li>ставит дату подтверждения токена;</li>
     *   <li>сохраняет токен;</li>
     *   <li>снимает блокировку с пользователя;</li>
     *   <li>делает пользователя активным;</li>
     *   <li>сохраняет пользователя;</li>
     *   <li>фиксирует событие обновления пользователя в outbox.</li>
     * </ol>
     *
     * @param token токен подтверждения
     */
    private void activateUser(ConfirmationToken token) {

        // Ставим дату фактического подтверждения токена.
        token.setConfirmedAt(LocalDateTime.now());
        confirmationTokenRepository.save(token);

        // Получаем пользователя, связанного с токеном.
        AppUser appUser = token.getAppUser();

        // Сохраняем "старое" состояние пользователя для outbox-события.
        AppUser oldUser = createUserSnapshotForOutbox(appUser);

        // Активируем пользователя.
        appUser.setLocked(false);
        appUser.setEnable(true);
        appUserRepository.save(appUser);

        // Пишем событие обновления в outbox.
        outboxService.saveEvent(
                OutboxAggregateType.USER,
                appUser.getId().toString(),
                OutboxEventType.UPDATED,
                appUser,
                oldUser
        );
    }

    // ============================
    // UserDetailsService
    // ============================

    /**
     * Загружает пользователя по email для механизма аутентификации Spring Security.
     *
     * <p>Метод вызывается во время логина. Он должен вернуть объект {@link UserDetails},
     * который содержит:</p>
     * <ul>
     *   <li>логин (в данном случае email);</li>
     *   <li>хэш пароля;</li>
     *   <li>список authorities/ролей для Spring Security.</li>
     * </ul>
     *
     * @param email email пользователя
     * @return объект {@link UserDetails}, понятный Spring Security
     * @throws UsernameNotFoundException если пользователь не найден или недоступен для входа
     * @throws EmailNotConfirmedException если email еще не подтвержден
     */
    @Override
    public UserDetails loadUserByUsername(String email) throws UsernameNotFoundException {

        String normalizedEmail = normalizeEmailValue(email);

        // Ищем пользователя по email.
        Who who = whoRepository.findByEmail(normalizedEmail)
                .orElseThrow(() -> new UsernameNotFoundException("Пользователь не найден"));

        AppUser appUser = who.getAppUser();

        // Если email не подтвержден, выбрасываем отдельное бизнес-исключение.
        if (isEmailNotConfirmed(appUser)) {
            throw new EmailNotConfirmedException("Email не подтверждён");
        }

        // Если пользователь заблокирован или отключен — не допускаем к аутентификации.
        if (appUser.isLocked() || !appUser.isEnable()) {
            throw new UsernameNotFoundException("Пользователь заблокирован или не подтверждён");
        }

        // Получаем секретные данные пользователя, в частности хэш пароля.
        DataSecret dataSecret = appUser.getDataSecret();

        // Возвращаем расширенный principal Spring Security.
        // В этот объект специально кладем соль, внутренний UUID и safe mode,
        // чтобы security-слой и соседний код не делали повторный запрос в БД
        // сразу после успешной загрузки пользователя.
        //
        // Authorities теперь тоже собираем из доменной модели ролей,
        // чтобы login flow и Spring Security видели одинаковую картину прав.
        return new UserSecurityPrincipal(
                normalizedEmail,
                dataSecret.getPassword(),
                dataSecret.getSalt(),
                appUser.getId(),
                appUser.isSafeMode(),
                buildGrantedAuthorities(appUser)
        );
    }

    /**
     * Собирает Spring Security authorities из доменной модели ролей пользователя.
     *
     * <p>Если ролей в БД нет или они нераспознаваемы,
     * пользователю принудительно оставляется хотя бы базовая роль USER.</p>
     */
    private List<SimpleGrantedAuthority> buildGrantedAuthorities(AppUser appUser) {

        // Забираем JSON-структуру ролей пользователя.
        Roles roles = appUser.getRoles();
        Map<String, Object> roleMap = roles != null ? roles.getAppUserRole() : null;

        // Нормализуем доменные роли к множеству без дублей.
        LinkedHashSet<String> normalizedRoles = normalizeRoles(roleMap);
        if (normalizedRoles.isEmpty()) {
            normalizedRoles.add(DEFAULT_ROLE);
        }

        // Превращаем доменные роли в формат Spring Security ROLE_*.
        List<SimpleGrantedAuthority> authorities = new ArrayList<>();
        for (String role : normalizedRoles) {
            authorities.add(new SimpleGrantedAuthority("ROLE_" + role));
        }
        return authorities;
    }

    /**
     * Проверяет, считается ли email пользователя неподтвержденным.
     *
     * <p>Логика простая:
     * если у пользователя есть токен подтверждения, но у него отсутствует
     * дата подтверждения, значит email еще не подтвержден.</p>
     *
     * @param appUser пользователь
     * @return true, если email еще не подтвержден; иначе false
     */
    private boolean isEmailNotConfirmed(AppUser appUser) {
        if (appUser == null) {
            return false;
        }
        ConfirmationToken token = appUser.getConfirmationToken();
        return token != null && token.getConfirmedAt() == null;
    }

    // ============================
    // Восстановление пароля
    // ============================

    /**
     * Выполняет сценарий восстановления пароля.
     *
     * <p>Алгоритм:</p>
     * <ol>
     *   <li>валидирует email;</li>
     *   <li>убеждается, что пользователь существует и доступен для восстановления;</li>
     *   <li>генерирует временный пароль;</li>
     *   <li>сохраняет временный пароль;</li>
     *   <li>отправляет пользователю письмо с новым паролем.</li>
     * </ol>
     *
     * @param email email пользователя
     */
    @Transactional(transactionManager = "transactionManager")
    public void forgotPassword(String email) {

        // Проверяем корректность email и сразу приводим его к каноническому виду.
        String normalizedEmail = normalizeAndValidateEmail(email);

        // Ищем и валидируем пользователя.
        AppUser appUser = validateUserForPasswordReset(normalizedEmail);

        // Генерируем временный пароль.
        String newPassword = passwordService.generateTemporaryPassword();

        // Сохраняем временный пароль в секретных данных пользователя.
        passwordService.setTemporaryPassword(appUser, newPassword);
        dataSecretRepository.save(appUser.getDataSecret());

        // Отправляем письмо пользователю.
        sendPasswordResetEmail(normalizedEmail, appUser.getName(), newPassword);
    }

    /**
     * Проверяет, что пользователь существует и его пароль можно восстанавливать.
     *
     * @param email email пользователя
     * @return сущность пользователя
     * @throws UsernameNotFoundException если пользователь не найден
     * @throws IllegalStateException если пользователь заблокирован или отключен
     */
    private AppUser validateUserForPasswordReset(String email) {

        // Ищем пользователя по email.
        Who who = whoRepository.findByEmail(email)
                .orElseThrow(() -> new UsernameNotFoundException("Пользователь не найден"));

        AppUser appUser = who.getAppUser();

        // Заблокированным или неактивным пользователям пароль не восстанавливаем.
        if (appUser.isLocked() || !appUser.isEnable()) {
            throw new IllegalStateException("Пользователь заблокирован");
        }

        return appUser;
    }

    /**
     * Отправляет пользователю письмо с временным паролем.
     *
     * @param email адрес получателя
     * @param name имя пользователя
     * @param newPassword новый временный пароль
     */
    private void sendPasswordResetEmail(String email, String name, String newPassword) {
        emailServiceClient.sendEmail(
                email,
                "Восстановление пароля",
                EmailTemplates.passwordReset(name, newPassword)
        );
    }

    /**
     * Проверяет, что токен подтверждения реально пришёл от клиента.
     */
    private String normalizePresentedConfirmationToken(String rawToken) {
        String normalizedToken = rawToken == null ? "" : rawToken.trim();
        if (normalizedToken.isBlank()) {
            throw new IllegalStateException("Токен не найден");
        }
        return normalizedToken;
    }

    /**
     * Нормализует email к каноническому виду.
     */
    private String normalizeEmailValue(String rawEmail) {
        return rawEmail == null ? "" : rawEmail.trim().toLowerCase(Locale.ROOT);
    }

    /**
     * Нормализует и валидирует email до работы с БД.
     */
    private String normalizeAndValidateEmail(String rawEmail) {
        String normalizedEmail = normalizeEmailValue(rawEmail);
        UserValidator.validateEmail(normalizedEmail);
        return normalizedEmail;
    }

    /**
     * Создаёт безопасный снимок пользователя для outbox.
     *
     * <p>Копируем только те поля, которые реально сериализуются в protobuf-контракт,
     * чтобы не создавать ложное ощущение "полной копии" всего агрегата.</p>
     */
    private AppUser createUserSnapshotForOutbox(AppUser sourceUser) {
        AppUser snapshotUser = new AppUser();
        snapshotUser.setId(sourceUser.getId());
        snapshotUser.setName(sourceUser.getName());
        snapshotUser.setAvatarUrl(sourceUser.getAvatarUrl());
        snapshotUser.setEnable(sourceUser.isEnable());
        snapshotUser.setLocked(sourceUser.isLocked());
        snapshotUser.setEndedGame(sourceUser.isEndedGame());
        snapshotUser.setSafeMode(sourceUser.isSafeMode());

        if (sourceUser.getWho() != null) {
            Who snapshotWho = new Who();
            snapshotWho.setId(sourceUser.getWho().getId());
            snapshotWho.setEmail(sourceUser.getWho().getEmail());
            snapshotWho.setRecentMessages(sourceUser.getWho().getRecentMessages());
            snapshotWho.setAppUser(snapshotUser);
            snapshotUser.setWho(snapshotWho);
        }

        if (sourceUser.getRoles() != null) {
            Roles snapshotRoles = new Roles();
            snapshotRoles.setId(sourceUser.getRoles().getId());
            snapshotRoles.setAppUserRole(sourceUser.getRoles().getAppUserRole());
            snapshotRoles.setAppUser(snapshotUser);
            snapshotUser.setRoles(snapshotRoles);
        }

        return snapshotUser;
    }

}
