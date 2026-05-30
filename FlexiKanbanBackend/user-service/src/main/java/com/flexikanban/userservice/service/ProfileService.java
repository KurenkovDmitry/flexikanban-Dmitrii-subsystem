package com.flexikanban.userservice.service;

import com.flexikanban.userservice.dto.UpdateUserRequest;
import com.flexikanban.userservice.dto.UserSessionsResponse;
import com.flexikanban.userservice.dto.UserProfileResponse;
import com.flexikanban.userservice.outbox.OutboxAggregateType;
import com.flexikanban.userservice.outbox.OutboxEventType;
import com.flexikanban.userservice.outbox.OutboxService;
import com.flexikanban.userservice.model.AppUser;
import com.flexikanban.userservice.model.Roles;
import com.flexikanban.userservice.model.Who;
import com.flexikanban.userservice.repository.UserRepository;
import com.flexikanban.userservice.validation.UserValidator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Сервис работы с профилем текущего аутентифицированного пользователя.
 *
 * <p>Основная задача сервиса:
 * предоставить операции чтения и обновления пользовательского профиля,
 * используя данные текущей сессии безопасности (SecurityContext).</p>
 *
 * <p>Что делает этот сервис:
 * <ul>
 *   <li>находит текущего пользователя по email из SecurityContext</li>
 *   <li>обновляет поля профиля: имя, пароль, safe mode, подписку на рассылку</li>
 *   <li>сохраняет и привязывает новый аватар при его загрузке</li>
 *   <li>пишет событие об изменении пользователя в outbox</li>
 *   <li>строит DTO профиля для ответа наружу</li>
 *   <li>извлекает список ролей из структуры Roles</li>
 * </ul>
 * </p>
 *
 * <p>Важно:
 * сервис работает именно с "текущим пользователем", а не с произвольным userId.
 * Это значит, что источник истины для поиска пользователя — текущая аутентификация.</p>
 *
 * <p>Также важно:
 * в методе обновления используется snapshot старого состояния пользователя,
 * чтобы затем передать "до" и "после" в outbox-событие.</p>
 */
@Service
@RequiredArgsConstructor
public class ProfileService {

    /**
     * Ключ со списком ролей внутри json-карты Roles.
     */
    private static final String ROLES_FIELD = "roles";

    /**
     * Сообщения об ошибках держим как константы,
     * чтобы они не расползались по нескольким методам.
     */
    private static final String USER_NOT_FOUND_MESSAGE = "Пользователь не найден";
    private static final String CURRENT_USER_NOT_AUTHENTICATED_MESSAGE = "Текущий пользователь не аутентифицирован";

    /**
     * Репозиторий пользователей.
     *
     * <p>Используется для:
     * <ul>
     *   <li>поиска текущего пользователя по email</li>
     *   <li>сохранения обновленного профиля</li>
     * </ul>
     * </p>
     */
    private final UserRepository userRepository;

    /**
     * Сервис работы с паролями.
     *
     * <p>Инкапсулирует:
     * <ul>
     *   <li>валидацию нового пароля</li>
     *   <li>генерацию соли</li>
     *   <li>хеширование и запись в DataSecret</li>
     * </ul>
     * </p>
     */
    private final PasswordService passwordService;

    /**
     * Сервис outbox-событий.
     *
     * <p>Используется для записи факта изменения пользователя
     * во внешнюю очередь/таблицу интеграционных событий.</p>
     */
    private final OutboxService outboxService;

    /**
     * Сервис хранения аватаров.
     *
     * <p>Используется для сохранения нового файла аватара
     * и получения публичного URL сохраненного изображения.</p>
     */
    private final AvatarStorageService avatarStorageService;

    /**
     * Единый источник времени для consent/timestamp логики.
     */
    private final Clock clock;

    /**
     * Сервис управления refresh-сессиями пользователя.
     *
     * <p>Через него профильный контур может:
     * <ul>
     *   <li>получать список активных сессий текущего пользователя</li>
     *   <li>завершать конкретную session-запись</li>
     * </ul>
     * </p>
     */
    private final RefreshTokenService refreshTokenService;

    /**
     * Упрощенный перегруженный метод обновления пользователя без аватара.
     *
     * <p>Нужен как удобная точка входа для сценариев,
     * где обновляются только текстовые/логические поля профиля.</p>
     *
     * <p>Важно:
     * транзакцию открываем уже здесь, потому что дальше идет внутренний вызов
     * {@code updateUser(request, null)} внутри того же bean.
     * Такой self-invocation не проходит через Spring proxy,
     * значит аннотация только на перегрузке ниже не защитит outbox-операцию.</p>
     *
     * @param request DTO с новыми значениями полей профиля
     * @return сохраненный объект пользователя
     */
    @Transactional(transactionManager = "transactionManager")
    public AppUser updateUser(UpdateUserRequest request) {
        return updateUser(request, null);
    }

    /**
     * Обновляет профиль текущего аутентифицированного пользователя.
     *
     * <p>Алгоритм работы:
     * <ol>
     *   <li>получает текущего пользователя из SecurityContext</li>
     *   <li>создает snapshot старого состояния</li>
     *   <li>при наличии файла сохраняет новый аватар</li>
     *   <li>обновляет переданные поля запроса</li>
     *   <li>записывает событие UPDATED в outbox</li>
     *   <li>сохраняет пользователя в БД</li>
     * </ol>
     * </p>
     *
     * <p>Обновляются только поля, которые переданы не null.
     * Поведение ближе к patch/update semantics, чем к полной замене профиля.</p>
     *
     * @param request DTO с новыми значениями данных профиля
     * @param avatarFile файл нового аватара; может быть null
     * @return сохраненный пользователь
     */
    @Transactional(transactionManager = "transactionManager")
    public AppUser updateUser(UpdateUserRequest request, MultipartFile avatarFile) {

        // Даже если controller уже подставляет пустой DTO,
        // сервисный слой не должен зависеть от конкретного web-адаптера.
        if (request == null) {
            throw new IllegalArgumentException("Запрос на обновление профиля не должен быть null");
        }

        // Получаем текущего пользователя на основании текущей аутентификации.
        AppUser user = getCurrentUser();

        // Делаем снимок старого состояния для outbox-события.
        AppUser oldUser = snapshotUser(user);

        // Если аватар передан и не пустой — сохраняем его в файловом хранилище.
        if (avatarFile != null && !avatarFile.isEmpty()) {
            String avatarUrl = avatarStorageService.storeAvatar(avatarFile, user.getId());
            user.setAvatarUrl(avatarUrl);
        }

        // Обновляем имя, только если оно явно передано в запросе.
        if (request.getName() != null) {
            updateName(user, request.getName());
        }

        // Обновляем пароль, только если он явно передан в запросе.
        if (request.getPassword() != null) {
            updatePassword(user, request.getPassword());
        }

        // Обновляем safe mode, только если поле присутствует.
        if (request.getSafeMode() != null) {
            user.setSafeMode(request.getSafeMode());
        }

        // Обновляем флаг подписки на маркетинговую рассылку
        // и связанный timestamp последнего явного consent.
        if (request.getMarketingNewsletterSubscribed() != null) {
            updateMarketingConsent(user, request.getMarketingNewsletterSubscribed());
        }

        // Обновляем флаг технической рассылки, только если поле присутствует.
        if (request.getTechnicalNewsletterSubscribed() != null) {
            user.setTechnicalNewsletterSubscribed(request.getTechnicalNewsletterSubscribed());
        }

        // Сохраняем событие изменения пользователя в outbox.
        // Здесь oldUser = состояние "до", user = состояние "после".
        outboxService.saveEvent(
                OutboxAggregateType.USER,
                user.getId().toString(),
                OutboxEventType.UPDATED,
                user,
                oldUser
        );

        // Сохраняем обновленного пользователя в БД и возвращаем результат.
        return userRepository.save(user);
    }

    /**
     * Удаляет текущий аватар пользователя и очищает ссылку в профиле.
     */
    @Transactional(transactionManager = "transactionManager")
    public void deleteCurrentUserAvatar() {
        AppUser user = getCurrentUser();

        // Даже если в профиле ссылка уже очищена, всё равно подчищаем файловый каталог,
        // чтобы убрать возможный мусор от старых несовместимых rollout-ов.
        avatarStorageService.deleteAllAvatars(user.getId());

        if (user.getAvatarUrl() == null) {
            return;
        }

        AppUser oldUser = snapshotUser(user);
        user.setAvatarUrl(null);

        outboxService.saveEvent(
                OutboxAggregateType.USER,
                user.getId().toString(),
                OutboxEventType.UPDATED,
                user,
                oldUser
        );

        userRepository.save(user);
    }

    /**
     * Возвращает профиль текущего аутентифицированного пользователя в виде DTO.
     *
     * <p>Метод не меняет состояние, а только проецирует сущность AppUser
     * в безопасный и удобный для API-ответа формат.</p>
     *
     * @return DTO профиля пользователя
     */
    public UserProfileResponse getCurrentProfile() {

        // Получаем текущего пользователя.
        AppUser user = getCurrentUser();

        // Собираем DTO профиля.
        return UserProfileResponse.builder()
                .id(user.getId())
                .email(Optional.ofNullable(user.getWho()).map(who -> who.getEmail()).orElse(null))
                .name(user.getName())
                .avatarUrl(user.getAvatarUrl())
                .enable(user.isEnable())
                .locked(user.isLocked())
                .endedGame(user.isEndedGame())
                .safeMode(user.isSafeMode())
                .marketingNewsletterSubscribed(user.isMarketingNewsletterSubscribed())
                .technicalNewsletterSubscribed(user.isTechnicalNewsletterSubscribed())
                .roles(extractRoles(user))
                .build();
    }

    /**
     * Возвращает активные сессии текущего пользователя.
     *
     * @param currentRefreshToken refresh token текущего браузера, если cookie была прислана
     * @return DTO со списком активных сессий
     */
    public UserSessionsResponse getCurrentSessions(String currentRefreshToken) {
        AppUser user = getCurrentUser();
        return refreshTokenService.getActiveSessions(resolveRequiredEmail(user), currentRefreshToken);
    }

    /**
     * Завершает конкретную сессию текущего пользователя.
     *
     * @param sessionId идентификатор session-записи
     * @param currentRefreshToken refresh token текущего браузера
     * @return true, если была завершена именно текущая сессия
     */
    public boolean terminateCurrentUserSession(UUID sessionId, String currentRefreshToken) {
        AppUser user = getCurrentUser();
        return refreshTokenService.terminateOwnedSession(resolveRequiredEmail(user), sessionId, currentRefreshToken);
    }

    /**
     * Обновляет имя пользователя с предварительной валидацией.
     *
     * @param user пользователь, у которого меняется имя
     * @param name новое имя
     */
    private void updateName(AppUser user, String name) {

        // Проверяем имя по правилам валидации доменной модели.
        UserValidator.validateName(name);

        // Сохраняем новое имя в сущность.
        user.setName(name);
    }

    /**
     * Обновляет пароль пользователя через специализированный PasswordService.
     *
     * @param user пользователь, которому меняется пароль
     * @param newPassword новый пароль в открытом виде
     */
    private void updatePassword(AppUser user, String newPassword) {

        // Передаем работу с паролем в отдельный сервис,
        // чтобы не смешивать в ProfileService криптографическую/валидационную логику.
        passwordService.setNewPassword(user, newPassword);
    }

    /**
     * Обновляет текущий opt-in на маркетинговую рассылку и фиксирует время consent.
     *
     * <p>Текущее решение хранит только последнее подтверждение consent,
     * а не полноценную историю его выдачи/отзыва.</p>
     */
    private void updateMarketingConsent(AppUser user, boolean subscribed) {
        user.setMarketingNewsletterSubscribed(subscribed);
        if (!subscribed) {
            user.setMarketingConsentGivenAt(null);
            return;
        }

        if (user.getMarketingConsentGivenAt() == null) {
            user.setMarketingConsentGivenAt(LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC));
        }
    }

    /**
     * Получает текущего аутентифицированного пользователя.
     *
     * <p>Источник данных:
     * {@link SecurityContextHolder}, из которого берется Authentication,
     * а затем его name интерпретируется как email пользователя.</p>
     *
     * <p>Ожидаемое поведение:
     * JWT / security filter должны положить в Authentication principal/name,
     * соответствующий email пользователя.</p>
     *
     * @return текущий пользователь из БД
     *
     * @throws IllegalArgumentException если пользователь по email не найден
     */
    private AppUser getCurrentUser() {

        // Получаем текущую аутентификацию.
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null) {
            throw new IllegalStateException(CURRENT_USER_NOT_AUTHENTICATED_MESSAGE);
        }

        // Берем name из authentication.
        String email = authentication.getName();
        if (email == null || email.isBlank()) {
            throw new IllegalStateException(CURRENT_USER_NOT_AUTHENTICATED_MESSAGE);
        }

        // Берем name из authentication.
        return userRepository.findByWho_Email(email.trim().toLowerCase(Locale.ROOT))
                .orElseThrow(() -> new IllegalArgumentException(USER_NOT_FOUND_MESSAGE));
    }

    /**
     * Возвращает нормализованный email из доменной модели пользователя.
     */
    private String resolveRequiredEmail(AppUser user) {
        if (user == null || user.getWho() == null || user.getWho().getEmail() == null) {
            throw new IllegalStateException("Не удалось определить email текущего пользователя");
        }

        String normalizedEmail = user.getWho().getEmail().trim().toLowerCase(Locale.ROOT);
        if (normalizedEmail.isBlank()) {
            throw new IllegalStateException("Не удалось определить email текущего пользователя");
        }
        return normalizedEmail;
    }

    /**
     * Создает снимок части состояния пользователя для последующего аудита/outbox.
     *
     * <p>Важно:
     * это НЕ глубокая копия всего графа объекта.
     * Копируются только основные поля и те вложенные данные,
     * которые реально нужны для outbox/audit-снимка.</p>
     *
     * <p>Назначение:
     * зафиксировать состояние пользователя "до изменения",
     * чтобы затем сравнить его с новым состоянием.</p>
     *
     * @param user исходный пользователь
     * @return новый объект AppUser с копией основных полей
     */
    private AppUser snapshotUser(AppUser user) {

        // Создаем новый объект-снимок.
        AppUser oldUser = new AppUser();

        // Копируем основные скалярные поля.
        oldUser.setId(user.getId());
        oldUser.setName(user.getName());
        oldUser.setAvatarUrl(user.getAvatarUrl());
        oldUser.setEnable(user.isEnable());
        oldUser.setLocked(user.isLocked());
        oldUser.setEndedGame(user.isEndedGame());
        oldUser.setSafeMode(user.isSafeMode());
        oldUser.setMarketingNewsletterSubscribed(user.isMarketingNewsletterSubscribed());
        oldUser.setTechnicalNewsletterSubscribed(user.isTechnicalNewsletterSubscribed());
        oldUser.setMarketingConsentGivenAt(user.getMarketingConsentGivenAt());
        oldUser.setUpdatedAt(user.getUpdatedAt());

        // Копируем связанные объекты отдельными инстансами,
        // чтобы outbox-снимок не "плыл" вслед за дальнейшими изменениями managed-сущности.
        oldUser.setRoles(copyRoles(user.getRoles(), oldUser));
        oldUser.setWho(copyWho(user.getWho(), oldUser));

        return oldUser;
    }

    /**
     * Извлекает список ролей пользователя из структуры Roles.
     *
     * <p>Ожидаемая модель данных:
     * внутри Roles есть map-подобная структура appUserRole,
     * в которой по ключу "roles" лежит либо:
     * <ul>
     *   <li>коллекция ролей</li>
     *   <li>одна строка с ролью</li>
     * </ul>
     * </p>
     *
     * <p>Если структура отсутствует или не соответствует ожиданиям,
     * возвращается пустой список.</p>
     *
     * @param user пользователь, из которого нужно извлечь роли
     * @return список строковых ролей
     */
    private List<String> extractRoles(AppUser user) {

        // Получаем объект ролей пользователя.
        Roles roles = user.getRoles();

        // Если ролей нет или внутренняя карта отсутствует — возвращаем пустой список.
        if (roles == null || roles.getAppUserRole() == null) {
            return List.of();
        }

        // Получаем map-представление ролей.
        Map<String, Object> roleMap = roles.getAppUserRole();

        // Достаем значение по ключу "roles".
        Object rolesValue = roleMap.get(ROLES_FIELD);

        // Если внутри коллекция — преобразуем каждый элемент в строку.
        if (rolesValue instanceof Collection<?> collection) {
            return collection.stream().map(Object::toString).collect(Collectors.toList());
        }

        // Если внутри одна строка — оборачиваем ее в список из одного элемента.
        if (rolesValue instanceof String singleRole) {
            return List.of(singleRole);
        }

        // Если формат не распознан — возвращаем пустой список.
        return List.of();
    }

    /**
     * Создаёт независимую копию сущности Who для snapshot.
     */
    private Who copyWho(Who sourceWho, AppUser snapshotOwner) {
        if (sourceWho == null) {
            return null;
        }

        Who copiedWho = new Who();
        copiedWho.setId(sourceWho.getId());
        copiedWho.setEmail(sourceWho.getEmail());
        copiedWho.setRecentMessages(sourceWho.getRecentMessages());
        copiedWho.setAppUser(snapshotOwner);
        return copiedWho;
    }

    /**
     * Создаёт независимую копию сущности Roles для snapshot.
     */
    private Roles copyRoles(Roles sourceRoles, AppUser snapshotOwner) {
        if (sourceRoles == null) {
            return null;
        }

        Roles copiedRoles = new Roles();
        copiedRoles.setId(sourceRoles.getId());
        copiedRoles.setAppUserRole(sourceRoles.getAppUserRole());
        copiedRoles.setAppUser(snapshotOwner);
        return copiedRoles;
    }
}
