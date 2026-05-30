package com.flexikanban.userservice.controller;

import com.flexikanban.userservice.dto.ImpersonationTokenRequest;
import com.flexikanban.userservice.model.AppUser;
import com.flexikanban.userservice.dto.TrustedClientCreateRequest;
import com.flexikanban.userservice.dto.TrustedClientUpdateRequest;
import com.flexikanban.userservice.model.TrustedClient;
import com.flexikanban.userservice.repository.WhoRepository;
import com.flexikanban.userservice.repository.UserRepository;
import com.flexikanban.userservice.security.jwt.JwtTokenProviderRS;
import com.flexikanban.userservice.service.RefreshTokenService;
import com.flexikanban.userservice.service.TrustedClientService;
import com.flexikanban.userservice.service.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.time.Clock;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Внутренний REST-контроллер user-service для межсервисных и административных операций.
 *
 * <p>Назначение:
 * предоставить набор служебных endpoint-ов, которые не предназначены
 * для обычного пользовательского frontend-а, а используются:
 * <ul>
 *   <li>другими внутренними сервисами</li>
 *   <li>административными инструментами</li>
 *   <li>операционными сценариями сопровождения</li>
 * </ul>
 * </p>
 *
 * <p>Какие задачи решает данный контроллер:
 * <ul>
 *   <li>получение маркетинговых подписчиков</li>
 *   <li>проверка safe mode по пользователю</li>
 *   <li>получение внутреннего контекста пользователя</li>
 *   <li>выпуск impersonation token</li>
 *   <li>выдача / отзыв admin-роли</li>
 *   <li>управление доверенными SSO-клиентами</li>
 * </ul>
 * </p>
 *
 * <p>Важно:
 * все endpoint-ы этого контроллера защищаются не стандартной пользовательской
 * аутентификацией, а отдельным внутренним токеном из заголовка
 * {@code X-Internal-Token}. Для самых чувствительных операций управления
 * admin-ролями дополнительно требуется отдельный токен
 * {@code X-Internal-Admin-Token}.</p>
 *
 * <p>Это означает, что безопасность данного контроллера напрямую зависит
 * от корректной конфигурации internal API token и от того, насколько надежно
 * этот токен хранится и передается между сервисами.</p>
 */
@Slf4j
@RestController
@RequestMapping("/api/users/internal")
@RequiredArgsConstructor
public class InternalController {

    /**
     * Имя заголовка с внутренним сервисным токеном.
     */
    private static final String INTERNAL_API_TOKEN_HEADER = "X-Internal-Token";

    /**
     * Имя заголовка с отдельным токеном для операций управления admin-ролями.
     */
    private static final String INTERNAL_ADMIN_ROLE_TOKEN_HEADER = "X-Internal-Admin-Token";
    private static final String ADMIN_PANEL_SOURCE_HEADER = "X-Admin-Panel";
    private static final String ADMIN_PANEL_EMAIL_HEADER = "X-Admin-Panel-Email";
    private static final String ADMIN_PANEL_ROLE_HEADER = "X-Admin-Panel-Role";
    private static final String ADMIN_PANEL_TIMESTAMP_HEADER = "X-Admin-Panel-Timestamp";
    private static final String ADMIN_PANEL_SIGNATURE_HEADER = "X-Admin-Panel-Signature";
    private static final String ADMIN_PANEL_SOURCE = "admin-panel";
    private static final long ADMIN_PANEL_MAX_SKEW_SECONDS = 300L;

    /**
     * Ключ стандартного поля ошибки в JSON-ответах internal API.
     */
    private static final String ERROR_RESPONSE_KEY = "error";

    /**
     * Claim c назначением impersonation token.
     */
    private static final String TOKEN_PURPOSE_CLAIM = "token_purpose";
    private static final String TOKEN_PURPOSE_IMPERSONATION = "impersonation";

    /**
     * Префикс Spring Security роли.
     */
    private static final String ROLE_PREFIX = "ROLE_";

    /**
     * Разделитель списка привилегированных ролей в конфигурации.
     */
    private static final String PRIVILEGED_ROLE_SEPARATOR = ",";
    private static final String ROLES_CLAIM = "roles";

    /**
     * Сообщение, которое отдаём наружу при проблемах с хранилищем trusted clients.
     */
    private static final String TRUSTED_CLIENT_STORAGE_ERROR_MESSAGE = "SSO client storage error";

    /**
     * Шаблон допустимого значения requestedBy.
     *
     * <p>Разрешаем только предсказуемый технический идентификатор: 
     * латиница нижнего регистра, цифры и несколько безопасных разделителей.</p>
     */
    private static final Pattern REQUESTED_BY_PATTERN = Pattern.compile("^[a-z0-9][a-z0-9._:-]*$");

    /**
     * Репозиторий для доступа к данным личности / контактной информации пользователя.
     *
     * <p>Используется, например, для:
     * <ul>
     *   <li>получения email-адресов маркетинговых подписчиков</li>
     *   <li>поиска email, связанного с пользователем</li>
     * </ul>
     * </p>
     */
    private final WhoRepository whoRepository;

    /**
     * Репозиторий для доступа к основной доменной сущности пользователя.
     *
     * <p>Используется для:
     * <ul>
     *   <li>поиска пользователя по UUID</li>
     *   <li>получения safe mode</li>
     *   <li>получения ролей и прочего пользовательского контекста</li>
     * </ul>
     * </p>
     */
    private final UserRepository userRepository;

    /**
     * Сервис пользовательской бизнес-логики.
     *
     * <p>В данном контроллере используется для:
     * <ul>
     *   <li>выдачи admin-роли по email</li>
     *   <li>отзыва admin-роли</li>
     *   <li>получения списка администраторов</li>
     * </ul>
     * </p>
     */
    private final UserService userService;

    /**
     * Сервис управления доверенными клиентами SSO / service-to-service доступа.
     *
     * <p>Через него выполняются:
     * <ul>
     *   <li>создание доверенных клиентов</li>
     *   <li>обновление параметров клиента</li>
     *   <li>ротация client secret</li>
     *   <li>удаление клиента</li>
     *   <li>получение списка клиентов</li>
     * </ul>
     * </p>
     */
    private final TrustedClientService trustedClientService;

    /**
     * Сервис проверки состояния refresh/access-сессий.
     *
     * <p>Нужен внутренним сервисам, которые должны быстро понять,
     * жив ли ещё device/session-контур конкретного пользователя.</p>
     */
    private final RefreshTokenService refreshTokenService;

    /**
     * Компонент для создания JWT access token.
     *
     * <p>В данном контроллере используется для выпуска специального
     * impersonation token, позволяющего временно действовать от имени
     * другого пользователя.</p>
     */
    private final JwtTokenProviderRS jwtTokenProviderRS;

    /**
     * Единый источник текущего времени.
     *
     * <p>Нужен для тестируемой и предсказуемой проверки TTL.
     * Это лучше, чем вызывать Instant.now() в нескольких местах контроллера.</p>
     */
    private final Clock clock;

    /**
     * Секретный внутренний токен для защиты internal API.
     *
     * <p>Источник значения:
     * берется из конфигурации приложения по ключу
     * {@code user.internal.api.token}.</p>
     *
     * <p>Если значение отсутствует, internal API должен считаться
     * неготовым к работе и возвращать ошибку конфигурации.</p>
     */
    @Value("${user.internal.api.token:}")
    private String internalApiToken;

    /**
     * Отдельный токен для особо чувствительных операций управления admin-ролями.
     *
     * <p>Если значение не задано, endpoint-ы выдачи/отзыва/list admin-ролей
     * считаются административно неготовыми и отвечают 503.</p>
     */
    @Value("${user.internal.admin-role.token:}")
    private String internalAdminRoleToken;

    @Value("${user.internal.admin-panel-signing-secret:${ADMIN_PANEL_REQUEST_SIGNING_SECRET:}}")
    private String adminPanelSigningSecret;

    /**
     * Максимально допустимый TTL impersonation token в секундах.
     *
     * <p>Даже internal tooling не должно уметь выпускать слишком долгоживущие
     * подменные токены без явной отдельной архитектурной договорённости.</p>
     */
    @Value("${user.internal.impersonation.max-ttl-seconds:1800}")
    private long impersonationMaxTtlSeconds;

    /**
     * Максимальная длина поля requestedBy.
     */
    @Value("${user.internal.impersonation.requested-by-max-length:64}")
    private int requestedByMaxLength;

    /**
     * Разрешает ли система вообще impersonation для привилегированных пользователей.
     *
     * <p>По умолчанию — нет. Это более безопасный enterprise-дефолт,
     * чем молчаливое разрешение подменного доступа к администраторам.</p>
     */
    @Value("${user.internal.impersonation.allow-privileged-targets:false}")
    private boolean allowPrivilegedImpersonationTargets;

    /**
     * Список ролей, которые считаются привилегированными целями для impersonation.
     *
     * <p>Поддерживаются как значения вида `ADMIN`, так и `ROLE_ADMIN`.
     * Внутри они нормализуются к формату `ROLE_*`.</p>
     */
    @Value("${user.internal.impersonation.privileged-roles:ADMIN}")
    private String privilegedImpersonationRoles;

    /**
     * Проверяет корректность внутреннего служебного токена,
     * переданного в заголовке {@code X-Internal-Token}.
     *
     * <p>Логика работы:
     * <ul>
     *   <li>если server-side токен не настроен, возвращается 503</li>
     *   <li>если переданный токен отсутствует или не совпадает, возвращается 403</li>
     *   <li>если все корректно, возвращается {@code null}</li>
     * </ul>
     * </p>
     *
     * <p>Особенность реализации:
     * метод возвращает либо готовый объект ошибки {@link ResponseEntity},
     * либо {@code null}. Это позволяет вызывающему коду быстро прервать обработку,
     * но требует внимательности при использовании.</p>
     *
     * @param providedToken токен, пришедший в HTTP-заголовке от клиента
     * @return объект ошибки ResponseEntity либо null, если токен валиден
     */
    private ResponseEntity<?> validateInternalToken(String providedToken) {
        return validateConfiguredToken(
                internalApiToken,
                providedToken,
                "Internal API token is not configured"
        );
    }

    /**
     * Валидирует отдельный токен для управления admin-ролями.
     *
     * @param providedToken токен из заголовка {@code X-Internal-Admin-Token}
     * @return объект ошибки ResponseEntity либо null, если токен валиден
     */
    private ResponseEntity<?> validateAdminRoleToken(String providedToken) {
        return validateConfiguredToken(
                internalAdminRoleToken,
                providedToken,
                "Internal admin role token is not configured"
        );
    }

    /**
     * Унифицированно валидирует любой конфигурируемый сервисный токен.
     *
     * @param expectedToken токен из server-side конфигурации
     * @param providedToken токен, который пришёл в запросе
     * @param notConfiguredMessage текст ошибки, если токен не настроен
     * @return объект ошибки ResponseEntity либо null, если токен валиден
     */
    private ResponseEntity<?> validateConfiguredToken(
            String expectedToken,
            String providedToken,
            String notConfiguredMessage
    ) {

        // Если server-side токен не настроен, связанный endpoint считаем недоступным.
        if (expectedToken == null || expectedToken.isBlank()) {
            return ResponseEntity.status(503).body(Map.of(ERROR_RESPONSE_KEY, notConfiguredMessage));
        }

        // Сравнение выполняем в constant-time стиле,
        // чтобы не усиливать риск тайминговых утечек по секретному токену.
        if (!isProvidedTokenValid(expectedToken, providedToken)) {
            return ResponseEntity.status(403).body(Map.of(ERROR_RESPONSE_KEY, "Forbidden"));
        }

        // null означает "ошибки нет, доступ разрешен".
        return null;
    }

    private ResponseEntity<?> validateAdminPanelRequest(Map<String, String> headers) {
        String secret = adminPanelSigningSecret == null ? "" : adminPanelSigningSecret.trim();
        if (secret.isBlank()) {
            return ResponseEntity.status(503).body(Map.of(ERROR_RESPONSE_KEY, "Admin-panel signing secret is not configured"));
        }

        if (!ADMIN_PANEL_SOURCE.equals(normalizeHeader(headers, ADMIN_PANEL_SOURCE_HEADER).toLowerCase(Locale.ROOT))) {
            return ResponseEntity.status(403).body(Map.of(ERROR_RESPONSE_KEY, "Admin-panel attestation is required"));
        }

        String email = normalizeHeader(headers, ADMIN_PANEL_EMAIL_HEADER).toLowerCase(Locale.ROOT);
        if (email.isBlank()) {
            return ResponseEntity.status(403).body(Map.of(ERROR_RESPONSE_KEY, "Admin-panel email is required"));
        }

        String role = normalizeHeader(headers, ADMIN_PANEL_ROLE_HEADER).toLowerCase(Locale.ROOT);
        if (!"admin".equals(role) && !"owner".equals(role)) {
            return ResponseEntity.status(403).body(Map.of(ERROR_RESPONSE_KEY, "Admin-panel role must be admin or owner"));
        }

        String timestampRaw = normalizeHeader(headers, ADMIN_PANEL_TIMESTAMP_HEADER);
        final long timestamp;
        try {
            timestamp = Long.parseLong(timestampRaw);
        } catch (NumberFormatException ex) {
            return ResponseEntity.status(403).body(Map.of(ERROR_RESPONSE_KEY, "Invalid admin-panel timestamp"));
        }
        long delta = clock.instant().getEpochSecond() - timestamp;
        if (delta > ADMIN_PANEL_MAX_SKEW_SECONDS || delta < -ADMIN_PANEL_MAX_SKEW_SECONDS) {
            return ResponseEntity.status(403).body(Map.of(ERROR_RESPONSE_KEY, "Stale admin-panel attestation"));
        }

        String providedSignature = normalizeHeader(headers, ADMIN_PANEL_SIGNATURE_HEADER).toLowerCase(Locale.ROOT);
        if (providedSignature.isBlank()) {
            return ResponseEntity.status(403).body(Map.of(ERROR_RESPONSE_KEY, "Admin-panel signature is required"));
        }

        String payload = String.join("\n", ADMIN_PANEL_SOURCE, email, role, timestampRaw);
        String expectedSignature = signAdminPanelPayload(secret, payload);
        if (!MessageDigest.isEqual(
                providedSignature.getBytes(StandardCharsets.UTF_8),
                expectedSignature.getBytes(StandardCharsets.UTF_8)
        )) {
            return ResponseEntity.status(403).body(Map.of(ERROR_RESPONSE_KEY, "Invalid admin-panel signature"));
        }

        return null;
    }

    private String normalizeHeader(Map<String, String> headers, String headerName) {
        if (headers == null || headers.isEmpty()) {
            return "";
        }
        for (Map.Entry<String, String> entry : headers.entrySet()) {
            if (entry.getKey() != null && entry.getKey().equalsIgnoreCase(headerName)) {
                return entry.getValue() == null ? "" : entry.getValue().trim();
            }
        }
        return "";
    }

    private String signAdminPanelPayload(String secret, String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] digest = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
            StringBuilder out = new StringBuilder(digest.length * 2);
            for (byte item : digest) {
                out.append(String.format("%02x", item & 0xff));
            }
            return out.toString();
        } catch (Exception ex) {
            throw new IllegalStateException("Cannot verify admin-panel signature", ex);
        }
    }

    /**
     * Возвращает список email-адресов пользователей,
     * подписанных на маркетинговую рассылку.
     *
     * <p>Требует передачи корректного внутреннего токена.</p>
     *
     * <p>Возвращаемый результат:
     * <ul>
     *   <li>общее количество email-адресов</li>
     *   <li>сам список email-адресов</li>
     * </ul>
     * </p>
     *
     * @param providedToken токен из заголовка X-Internal-Token
     * @return список подписчиков или ошибка авторизации
     */
    @GetMapping("/marketing-subscribers")
    public ResponseEntity<?> marketingSubscribers(
            @RequestHeader(value = INTERNAL_API_TOKEN_HEADER, required = false) String providedToken,
            @RequestHeader Map<String, String> requestHeaders
    ) {
        // Сначала проверяем право доступа к internal API.
        ResponseEntity<?> tokenError = validateInternalToken(providedToken);
        if (tokenError != null) {
            return tokenError;
        }

        ResponseEntity<?> adminPanelError = validateAdminPanelRequest(requestHeaders);
        if (adminPanelError != null) {
            return adminPanelError;
        }

        // Получаем email-адреса пользователей, давших согласие на маркетинговую рассылку.
        List<String> emails = whoRepository.findEmailsForMarketingNewsletter();

        // Формируем удобный ответ с количеством и списком.
        Map<String, Object> body = new HashMap<>();
        body.put("total", emails.size());
        body.put("emails", emails);

        return ResponseEntity.ok(body);
    }

    /**
     * Возвращает признак safe mode для пользователя по его UUID.
     *
     * <p>Требует:
     * <ul>
     *   <li>корректный X-Internal-Token</li>
     *   <li>обязательный query-параметр {@code userId}</li>
     * </ul>
     * </p>
     *
     * <p>Используется, когда другому сервису нужно быстро узнать,
     * включен ли у пользователя специальный режим повышенной безопасности.</p>
     *
     * @param providedToken токен из заголовка X-Internal-Token
     * @param userIDRaw сырой UUID пользователя в строковом виде
     * @return safe mode контекст пользователя либо ошибка
     */
    @GetMapping("/safe-mode")
    public ResponseEntity<?> safeModeByUserID(
            @RequestHeader(value = INTERNAL_API_TOKEN_HEADER, required = false) String providedToken,
            @RequestParam(name = "userId", required = false) String userIDRaw
    ) {

        // Проверяем внутренний токен.
        ResponseEntity<?> tokenError = validateInternalToken(providedToken);
        if (tokenError != null) {
            return tokenError;
        }

        // Нормализуем входную строку userId.
        String trimmed = userIDRaw == null ? "" : userIDRaw.trim();

        // Проверяем, что параметр вообще был передан.
        if (trimmed.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "userId is required"));
        }

        // Пытаемся распарсить UUID.
        final UUID userID;
        try {
            userID = UUID.fromString(trimmed);
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", "userId is invalid"));
        }

        // Ищем пользователя и возвращаем только необходимый минимум данных.
        return userRepository.findById(userID)
                .<ResponseEntity<?>>map(user -> ResponseEntity.ok(Map.of(
                        "userId", userID.toString(),
                        "safeMode", user.isSafeMode()
                )))
                .orElseGet(() -> ResponseEntity.status(404).body(Map.of("error", "Пользователь не найден")));
    }

    /**
     * Возвращает расширенный внутренний контекст пользователя по UUID.
     *
     * <p>Требует:
     * <ul>
     *   <li>корректный X-Internal-Token</li>
     *   <li>валидный query-параметр {@code userId}</li>
     * </ul>
     * </p>
     *
     * <p>Возвращаемые данные формируются методом {@link #serializeUserContext(AppUser)}
     * и включают базовый набор полей, важных для внутреннего взаимодействия сервисов.</p>
     *
     * @param providedToken токен из заголовка X-Internal-Token
     * @param userIDRaw сырой UUID пользователя
     * @return пользовательский контекст либо ошибка
     */
    @GetMapping("/context")
    public ResponseEntity<?> userContext(
            @RequestHeader(value = INTERNAL_API_TOKEN_HEADER, required = false) String providedToken,
            @RequestHeader Map<String, String> requestHeaders,
            @RequestParam(name = "userId", required = false) String userIDRaw
    ) {

        // Проверяем служебный токен доступа.
        ResponseEntity<?> tokenError = validateInternalToken(providedToken);
        if (tokenError != null) {
            return tokenError;
        }

        ResponseEntity<?> adminPanelError = validateAdminPanelRequest(requestHeaders);
        if (adminPanelError != null) {
            return adminPanelError;
        }

        // Парсим и валидируем UUID пользователя.
        final UUID userID;
        try {
            userID = parseRequiredUserID(userIDRaw);
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        }

        // Ищем пользователя и, если он найден, сериализуем его внутренний контекст.
        return userRepository.findById(userID)
                .<ResponseEntity<?>>map(user -> ResponseEntity.ok(serializeUserContext(user)))
                .orElseGet(() -> ResponseEntity.status(404).body(Map.of("error", "Пользователь не найден")));
    }

    /**
     * Возвращает признак активности session_id для конкретного пользователя.
     *
     * <p>Используется внутренними сервисами, которым нужно быстро погасить уже отозванную
     * браузерную сессию без ожидания истечения TTL access token или ручного refresh страницы.</p>
     */
    @GetMapping("/access-session")
    public ResponseEntity<?> accessSessionActive(
            @RequestHeader(value = INTERNAL_API_TOKEN_HEADER, required = false) String providedToken,
            @RequestParam(name = "userId", required = false) String userIDRaw,
            @RequestParam(name = "sessionId", required = false) String sessionIDRaw
    ) {
        ResponseEntity<?> tokenError = validateInternalToken(providedToken);
        if (tokenError != null) {
            return tokenError;
        }

        final UUID userID;
        try {
            userID = parseRequiredUserID(userIDRaw);
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        }

        final UUID sessionID;
        try {
            sessionID = parseRequiredSessionID(sessionIDRaw);
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        }

        return userRepository.findById(userID)
                .<ResponseEntity<?>>map(user -> {
                    String ownerEmail = requireNormalizedUserEmail(user);
                    boolean active = refreshTokenService.isAccessSessionActive(ownerEmail, sessionID);
                    return ResponseEntity.ok(Map.of(
                            "userId", userID.toString(),
                            "sessionId", sessionID.toString(),
                            "active", active
                    ));
                })
                .orElseGet(() -> ResponseEntity.status(404).body(Map.of("error", "Пользователь не найден")));
    }

    /**
     * Создает impersonation access token для временного действия от имени пользователя.
     *
     * <p>Требует:
     * <ul>
     *   <li>корректный X-Internal-Token</li>
     *   <li>валидное тело запроса {@link ImpersonationTokenRequest}</li>
     * </ul>
     * </p>
     *
     * <p>Смысл impersonation token:
     * уполномоченный внутренний сервис или административный инструмент
     * получает временный JWT, внутри которого явно отмечено,
     * что это не обычный пользовательский токен, а токен "действия от имени".</p>
     *
     * <p>В токен добавляются специальные claims, например:
     * <ul>
     *   <li>{@code act_as=true}</li>
     *   <li>{@code impersonated_by}</li>
     *   <li>{@code impersonation_expires_at}</li>
     *   <li>{@code delete_access}</li>
     * </ul>
     * </p>
     *
     * @param providedToken токен из заголовка X-Internal-Token
     * @param request тело запроса с параметрами impersonation token
     * @return сгенерированный access token и контекст пользователя либо ошибка
     */
    @PostMapping("/impersonation-token")
    public ResponseEntity<?> createImpersonationToken(
            @RequestHeader(value = INTERNAL_API_TOKEN_HEADER, required = false) String providedToken,
            @RequestHeader Map<String, String> requestHeaders,
            @RequestBody(required = false) ImpersonationTokenRequest request
    ) {

        // Проверяем внутренний токен доступа.
        ResponseEntity<?> tokenError = validateInternalToken(providedToken);
        if (tokenError != null) {
            return tokenError;
        }

        ResponseEntity<?> adminPanelError = validateAdminPanelRequest(requestHeaders);
        if (adminPanelError != null) {
            return adminPanelError;
        }

        // Проверяем наличие тела запроса.
        if (request == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "request body is required"));
        }

        // Парсим и валидируем входные данные:
        // - обязательный userId
        // - обязательный expiresAt в будущем
        // - необязательный deleteAccessExpiresAt в будущем
        final UUID userID;
        final Instant expiresAt;
        final Instant deleteAccessExpiresAt;
        final String requestedBy;
        try {
            userID = parseRequiredUserID(request.getUserId());
            expiresAt = parseRequiredFutureInstant(request.getExpiresAt(), "expiresAt");
            deleteAccessExpiresAt = parseOptionalFutureInstant(request.getDeleteAccessExpiresAt(), "deleteAccessExpiresAt");

            // Проверяем, что расширенное delete-окно не переживает основной impersonation token.
            ensureDeleteAccessDoesNotOutliveMainExpiry(deleteAccessExpiresAt, expiresAt);

            // Дополнительно режем максимальный TTL impersonation token,
            // чтобы tooling не мог выдать слишком долгоживущий подменный доступ.
            ensureImpersonationTtl(expiresAt);

            // requestedBy должен быть коротким и предсказуемым техническим идентификатором.
            requestedBy = normalizeAndValidateRequestedBy(request.getRequestedBy());
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of(ERROR_RESPONSE_KEY, ex.getMessage()));
        }

        // Ищем пользователя и, если он найден, создаем токен действия от его имени.
        return userRepository.findById(userID)
                .<ResponseEntity<?>>map(user -> {
                    // Один раз извлекаем нормализованные роли пользователя:
                    // они нужны и для policy-check, и для будущего JWT.
                    List<String> tokenRoles = extractTokenRoles(user);

                    // По умолчанию не разрешаем impersonation привилегированных пользователей.
                    ResponseEntity<?> privilegedTargetPolicyError =
                            validatePrivilegedImpersonationTarget(user, tokenRoles, requestedBy);
                    if (privilegedTargetPolicyError != null) {
                        return privilegedTargetPolicyError;
                    }

                    // Собираем JWT claims для impersonation token.
                    Map<String, Object> claims = new HashMap<>();
                    claims.put("user_id", userID.toString());
                    claims.put("safe_mode", user.isSafeMode());
                    claims.put("act_as", true);
                    claims.put("impersonated_by", requestedBy);
                    claims.put("impersonation_expires_at", expiresAt.toString());
                    claims.put(TOKEN_PURPOSE_CLAIM, TOKEN_PURPOSE_IMPERSONATION);

                    // Вычисляем, разрешен ли delete access, и если да —
                    // добавляем срок его действия в claims.
                    boolean deleteAccess = deleteAccessExpiresAt != null;
                    claims.put("delete_access", deleteAccess);
                    if (deleteAccess) {
                        claims.put("delete_access_expires_at", deleteAccessExpiresAt.toString());
                    }

                    // Если у пользователя есть роли — добавляем уже нормализованный список строк,
                    // а не сырой JSON-объект роли из БД.
                    if (!tokenRoles.isEmpty()) {
                        claims.put(ROLES_CLAIM, tokenRoles);
                    }

                    // Создаем access token с указанным subject и сроком действия.
                    String accessToken = jwtTokenProviderRS.createAccessToken(resolveSubject(user), claims, expiresAt);

                    // Пишем короткий аудит без самого токена и без секрета.
                    log.info(
                            "Issued impersonation token: requestedBy={}, userId={}, expiresAt={}, deleteAccess={}",
                            requestedBy,
                            userID,
                            expiresAt,
                            deleteAccess
                    );

                    // Формируем ответ клиенту.
                    Map<String, Object> response = new HashMap<>();
                    response.put("accessToken", accessToken);
                    response.put("actingAs", serializeUserContext(user));
                    response.put("expiresAt", expiresAt.toString());
                    response.put("deleteAccess", deleteAccess);

                    // Если delete access ограничен по времени — возвращаем и этот срок.
                    if (deleteAccess) {
                        response.put("deleteAccessExpiresAt", deleteAccessExpiresAt.toString());
                    }

                    return ResponseEntity.ok(response);
                })
                .orElseGet(() -> ResponseEntity.status(404).body(Map.of("error", "Пользователь не найден")));
    }

    /**
     * Выдает пользователю admin-роль по email.
     *
     * <p>Требует:
     * <ul>
     *   <li>корректный X-Internal-Token</li>
     *   <li>тело запроса с полем {@code email}</li>
     * </ul>
     * </p>
     *
     * @param providedToken токен из заголовка X-Internal-Token
     * @param payload произвольный JSON-объект, из которого извлекается поле email
     * @return результат операции выдачи admin-роли либо ошибка
     */
    @PostMapping("/roles/admin")
    public ResponseEntity<?> grantAdminRole(
            @RequestHeader(value = INTERNAL_API_TOKEN_HEADER, required = false) String providedToken,
            @RequestHeader(value = INTERNAL_ADMIN_ROLE_TOKEN_HEADER, required = false) String providedAdminRoleToken,
            @RequestHeader Map<String, String> requestHeaders,
            @RequestBody(required = false) Map<String, Object> payload
    ) {

        // Проверяем токен внутреннего API.
        ResponseEntity<?> tokenError = validateInternalToken(providedToken);
        if (tokenError != null) {
            return tokenError;
        }

        // Для операций выдачи admin-прав нужен отдельный токен,
        // чтобы они были отделены от остальных internal endpoint-ов.
        ResponseEntity<?> adminRoleTokenError = validateAdminRoleToken(providedAdminRoleToken);
        if (adminRoleTokenError != null) {
            return adminRoleTokenError;
        }

        ResponseEntity<?> adminPanelError = validateAdminPanelRequest(requestHeaders);
        if (adminPanelError != null) {
            return adminPanelError;
        }

        // Извлекаем email из универсального payload.
        String email = "";
        if (payload != null && payload.get("email") != null) {
            email = String.valueOf(payload.get("email")).trim().toLowerCase(Locale.ROOT);
        }

        // Проверяем обязательность email.
        if (email.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "email is required"));
        }

        try {
            // Проверяем обязательность email.
            return ResponseEntity.ok(userService.grantAdminRoleByEmail(email));
        } catch (NoSuchElementException e) {
            return ResponseEntity.status(404).body(Map.of("error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * Возвращает список пользователей с admin-ролью.
     *
     * @param providedToken токен из заголовка X-Internal-Token
     * @return список администраторов либо ошибка авторизации
     */
    @GetMapping("/roles/admin")
    public ResponseEntity<?> listAdminRoles(
            @RequestHeader(value = INTERNAL_API_TOKEN_HEADER, required = false) String providedToken,
            @RequestHeader(value = INTERNAL_ADMIN_ROLE_TOKEN_HEADER, required = false) String providedAdminRoleToken,
            @RequestHeader Map<String, String> requestHeaders
    ) {

        // Проверяем внутренний токен.
        ResponseEntity<?> tokenError = validateInternalToken(providedToken);
        if (tokenError != null) {
            return tokenError;
        }

        // Список администраторов тоже считаем чувствительной операцией,
        // поэтому защищаем его отдельным токеном.
        ResponseEntity<?> adminRoleTokenError = validateAdminRoleToken(providedAdminRoleToken);
        if (adminRoleTokenError != null) {
            return adminRoleTokenError;
        }

        ResponseEntity<?> adminPanelError = validateAdminPanelRequest(requestHeaders);
        if (adminPanelError != null) {
            return adminPanelError;
        }

        return ResponseEntity.ok(userService.listAdmins());
    }

    /**
     * Отзывает admin-роль у пользователя по email.
     *
     * <p>Email передается query-параметром.</p>
     *
     * @param providedToken токен из заголовка X-Internal-Token
     * @param email email пользователя, у которого нужно отозвать admin-роль
     * @return результат отзыва роли либо ошибка
     */
    @DeleteMapping("/roles/admin")
    public ResponseEntity<?> revokeAdminRole(
            @RequestHeader(value = INTERNAL_API_TOKEN_HEADER, required = false) String providedToken,
            @RequestHeader(value = INTERNAL_ADMIN_ROLE_TOKEN_HEADER, required = false) String providedAdminRoleToken,
            @RequestHeader Map<String, String> requestHeaders,
            @RequestParam(name = "email", required = false) String email
    ) {

        // Проверяем доступ к internal API.
        ResponseEntity<?> tokenError = validateInternalToken(providedToken);
        if (tokenError != null) {
            return tokenError;
        }

        // Отзыв admin-прав так же требует отдельного административного токена.
        ResponseEntity<?> adminRoleTokenError = validateAdminRoleToken(providedAdminRoleToken);
        if (adminRoleTokenError != null) {
            return adminRoleTokenError;
        }

        ResponseEntity<?> adminPanelError = validateAdminPanelRequest(requestHeaders);
        if (adminPanelError != null) {
            return adminPanelError;
        }

        // Нормализуем email.
        String candidate = email == null ? "" : email.trim().toLowerCase(Locale.ROOT);

        // Проверяем обязательность email.
        if (candidate.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "email is required"));
        }

        try {
            return ResponseEntity.ok(userService.revokeAdminRoleByEmail(candidate));
        } catch (NoSuchElementException e) {
            return ResponseEntity.status(404).body(Map.of("error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * Возвращает список доверенных SSO-клиентов.
     *
     * <p>Используется для административного просмотра текущих внутренних клиентов,
     * которым разрешено взаимодействовать с системой.</p>
     *
     * @param providedToken токен из заголовка X-Internal-Token
     * @return список клиентов и их количество либо ошибка
     */
    @GetMapping("/sso/clients")
    public ResponseEntity<?> listTrustedClients(
            @RequestHeader(value = INTERNAL_API_TOKEN_HEADER, required = false) String providedToken,
            @RequestHeader Map<String, String> requestHeaders
    ) {

        // Проверяем внутренний токен.
        ResponseEntity<?> tokenError = validateInternalToken(providedToken);
        if (tokenError != null) {
            return tokenError;
        }

        ResponseEntity<?> adminPanelError = validateAdminPanelRequest(requestHeaders);
        if (adminPanelError != null) {
            return adminPanelError;
        }

        try {

            // Готовим коллекцию сериализованных клиентов для ответа.
            List<Map<String, Object>> items = new ArrayList<>();

            // Загружаем клиентов из сервиса и преобразуем доменные объекты в JSON-friendly структуру.
            for (TrustedClient client : trustedClientService.listClients()) {
                items.add(serializeClient(client));
            }

            return ResponseEntity.ok(Map.of(
                    "total", items.size(),
                    "clients", items
            ));
        } catch (DataAccessException e) {
            return storageError(e);
        }
    }

    /**
     * Создает нового доверенного SSO-клиента.
     *
     * <p>После создания клиентского секрета он возвращается в ответе
     * только один раз.</p>
     *
     * @param providedToken токен из заголовка X-Internal-Token
     * @param request DTO с параметрами нового клиента
     * @return созданный клиент, его secret и предупреждение либо ошибка
     */
    @PostMapping("/sso/clients")
    public ResponseEntity<?> createTrustedClient(
            @RequestHeader(value = INTERNAL_API_TOKEN_HEADER, required = false) String providedToken,
            @RequestHeader Map<String, String> requestHeaders,
            @RequestBody(required = false) TrustedClientCreateRequest request
    ) {

        // Проверяем внутренний токен.
        ResponseEntity<?> tokenError = validateInternalToken(providedToken);
        if (tokenError != null) {
            return tokenError;
        }

        ResponseEntity<?> adminPanelError = validateAdminPanelRequest(requestHeaders);
        if (adminPanelError != null) {
            return adminPanelError;
        }

        try {

            // Создаем клиента и получаем "одноразово показываемый" секрет.
            TrustedClientService.IssuedTrustedClientSecret issued = trustedClientService.createClient(request);
            return ResponseEntity.ok(serializeIssuedClient(issued));
        } catch (DataAccessException e) {
            return storageError(e);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * Обновляет существующего доверенного клиента по clientId.
     *
     * @param providedToken токен из заголовка X-Internal-Token
     * @param clientId идентификатор клиента
     * @param request DTO с изменяемыми параметрами клиента
     * @return обновленный клиент либо ошибка
     */
    @PutMapping("/sso/clients/{clientId}")
    public ResponseEntity<?> updateTrustedClient(
            @RequestHeader(value = INTERNAL_API_TOKEN_HEADER, required = false) String providedToken,
            @RequestHeader Map<String, String> requestHeaders,
            @PathVariable("clientId") String clientId,
            @RequestBody(required = false) TrustedClientUpdateRequest request
    ) {

        // Проверяем внутренний токен.
        ResponseEntity<?> tokenError = validateInternalToken(providedToken);
        if (tokenError != null) {
            return tokenError;
        }

        ResponseEntity<?> adminPanelError = validateAdminPanelRequest(requestHeaders);
        if (adminPanelError != null) {
            return adminPanelError;
        }

        try {

            // Выполняем обновление клиента.
            TrustedClient updated = trustedClientService.updateClient(clientId, request);
            return ResponseEntity.ok(serializeClient(updated));
        } catch (DataAccessException e) {
            return storageError(e);
        } catch (NoSuchElementException e) {
            return ResponseEntity.status(404).body(Map.of("error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * Выполняет ротацию client secret у доверенного клиента.
     *
     * <p>Новый секрет возвращается в ответе только один раз,
     * поэтому его нужно сохранить сразу после вызова endpoint-а.</p>
     *
     * @param providedToken токен из заголовка X-Internal-Token
     * @param clientId идентификатор клиента
     * @return обновленные данные клиента и новый secret либо ошибка
     */
    @PostMapping("/sso/clients/{clientId}/rotate-secret")
    public ResponseEntity<?> rotateTrustedClientSecret(
            @RequestHeader(value = INTERNAL_API_TOKEN_HEADER, required = false) String providedToken,
            @RequestHeader Map<String, String> requestHeaders,
            @PathVariable("clientId") String clientId
    ) {

        // Проверяем внутренний токен.
        ResponseEntity<?> tokenError = validateInternalToken(providedToken);
        if (tokenError != null) {
            return tokenError;
        }

        ResponseEntity<?> adminPanelError = validateAdminPanelRequest(requestHeaders);
        if (adminPanelError != null) {
            return adminPanelError;
        }

        try {

            // Создаем новый secret для существующего клиента.
            TrustedClientService.IssuedTrustedClientSecret issued = trustedClientService.rotateSecret(clientId);
            return ResponseEntity.ok(serializeIssuedClient(issued));
        } catch (DataAccessException e) {
            return storageError(e);
        } catch (NoSuchElementException e) {
            return ResponseEntity.status(404).body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * Удаляет доверенного клиента по clientId.
     *
     * @param providedToken токен из заголовка X-Internal-Token
     * @param clientId идентификатор клиента
     * @return HTTP 204 при успешном удалении либо ошибка
     */
    @DeleteMapping("/sso/clients/{clientId}")
    public ResponseEntity<?> deleteTrustedClient(
            @RequestHeader(value = INTERNAL_API_TOKEN_HEADER, required = false) String providedToken,
            @RequestHeader Map<String, String> requestHeaders,
            @PathVariable("clientId") String clientId
    ) {

        // Проверяем внутренний токен.
        ResponseEntity<?> tokenError = validateInternalToken(providedToken);
        if (tokenError != null) {
            return tokenError;
        }

        ResponseEntity<?> adminPanelError = validateAdminPanelRequest(requestHeaders);
        if (adminPanelError != null) {
            return adminPanelError;
        }

        try {

            // Удаляем клиента через сервис.
            trustedClientService.deleteClient(clientId);
            return ResponseEntity.noContent().build();
        } catch (DataAccessException e) {
            return storageError(e);
        } catch (NoSuchElementException e) {
            return ResponseEntity.status(404).body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * Преобразует ошибку доступа к хранилищу / БД в унифицированный HTTP-ответ.
     *
     * <p>Назначение:
     * не дублировать в каждом endpoint-е одинаковую логику обработки
     * {@link DataAccessException}.</p>
     *
     * <p>Если у ошибки есть конкретная первопричина с текстом, она включается
     * в сообщение ответа.</p>
     *
     * @param error ошибка уровня доступа к данным
     * @return HTTP 500 с описанием ошибки хранения SSO-клиентов
     */
    private ResponseEntity<Map<String, Object>> storageError(DataAccessException error) {

        // Пытаемся извлечь наиболее конкретную первопричину ошибки.
        Throwable root = error.getMostSpecificCause();

        // Серверную деталь логируем только на backend-стороне,
        // чтобы не отдавать наружу текст SQL/driver-ошибок.
        log.error("Trusted client storage error", root == null ? error : root);

        return ResponseEntity.status(500).body(Map.of(ERROR_RESPONSE_KEY, TRUSTED_CLIENT_STORAGE_ERROR_MESSAGE));
    }

    /**
     * Сериализует результат создания / ротации доверенного клиента,
     * включая одноразово отображаемый client secret.
     *
     * <p>Важно:
     * этот метод намеренно добавляет предупреждение,
     * что секрет показывается только один раз.</p>
     *
     * @param issued объект с клиентом и новым secret
     * @return структура ответа для HTTP API
     */
    private Map<String, Object> serializeIssuedClient(TrustedClientService.IssuedTrustedClientSecret issued) {

        // Берем базовую сериализацию клиента.
        Map<String, Object> body = new HashMap<>(serializeClient(issued.client()));

        // Добавляем секрет, который виден только в момент выдачи.
        body.put("clientSecret", issued.clientSecret());

        // Добавляем предупреждение для API-клиента/оператора.
        body.put("warning", "Секрет показывается только один раз. Сохраните его до закрытия ответа.");

        return body;
    }

    /**
     * Сериализует доменную сущность доверенного клиента в JSON-friendly map.
     *
     * <p>Назначение:
     * отделить внутреннюю модель БД / доменную модель
     * от наружного формата ответа контроллера.</p>
     *
     * @param client доменный объект доверенного клиента
     * @return map с основными полями клиента
     */
    private Map<String, Object> serializeClient(TrustedClient client) {

        // Создаем ответную структуру.
        Map<String, Object> body = new HashMap<>();

        // Базовая идентификация клиента.
        body.put("clientId", client.getClientId());
        body.put("displayName", client.getDisplayName());
        body.put("description", client.getDescription());

        // Флаги активности и разрешений клиента.
        body.put("active", client.isActive());
        body.put("allowIntrospection", client.isAllowIntrospection());

        // Временные метки переводим в ISO-8601 строку.
        body.put("createdAt", instantToIso(client.getCreatedAt()));
        body.put("updatedAt", instantToIso(client.getUpdatedAt()));
        body.put("lastUsedAt", instantToIso(client.getLastUsedAt()));
        body.put("lastRotatedAt", instantToIso(client.getLastRotatedAt()));

        return body;
    }

    /**
     * Валидирует и парсит обязательный UUID пользователя.
     *
     * <p>Если значение отсутствует или не является корректным UUID,
     * выбрасывается {@link IllegalArgumentException} с понятным текстом.</p>
     *
     * @param userIDRaw сырой входной userId
     * @return распарсенный UUID пользователя
     */
    private UUID parseRequiredUserID(String userIDRaw) {

        // Нормализуем входную строку.
        String trimmed = userIDRaw == null ? "" : userIDRaw.trim();

        // Проверяем обязательность поля.
        if (trimmed.isBlank()) {
            throw new IllegalArgumentException("userId is required");
        }

        try {

            // Пытаемся преобразовать строку в UUID.
            return UUID.fromString(trimmed);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("userId is invalid");
        }
    }

    /**
     * Валидирует и парсит обязательный момент времени в формате ISO-8601.
     *
     * <p>Условия валидности:
     * <ul>
     *   <li>поле обязательно</li>
     *   <li>строка должна быть корректным {@link Instant}</li>
     *   <li>момент времени должен лежать в будущем</li>
     * </ul>
     * </p>
     *
     * @param raw исходная строка
     * @param fieldName имя поля для формирования понятного текста ошибки
     * @return распарсенный future Instant
     */
    private Instant parseRequiredFutureInstant(String raw, String fieldName) {

        // Нормализуем входную строку.
        String candidate = raw == null ? "" : raw.trim();

        // Проверяем обязательность поля.
        if (candidate.isBlank()) {
            throw new IllegalArgumentException(fieldName + " is required");
        }

        // Пытаемся распарсить ISO-8601 instant.
        final Instant parsed;
        try {
            parsed = Instant.parse(candidate);
        } catch (DateTimeParseException ex) {
            throw new IllegalArgumentException(fieldName + " must be an ISO-8601 instant");
        }

        // Разрешаем использовать только время в будущем.
        if (!parsed.isAfter(clock.instant())) {
            throw new IllegalArgumentException(fieldName + " must be in the future");
        }

        return parsed;
    }

    /**
     * Валидирует и парсит необязательный future Instant.
     *
     * <p>Если значение пустое — возвращается {@code null}.
     * Если значение передано, применяются те же правила,
     * что и в {@link #parseRequiredFutureInstant(String, String)}.</p>
     *
     * @param raw исходная строка
     * @param fieldName имя поля для текста ошибки
     * @return распарсенный Instant либо null
     */
    private Instant parseOptionalFutureInstant(String raw, String fieldName) {

        // Нормализуем входную строку.
        String candidate = raw == null ? "" : raw.trim();

        // Пустое значение означает "не задано".
        if (candidate.isBlank()) {
            return null;
        }

        // Если значение есть — применяем обычную строгую валидацию future instant.
        return parseRequiredFutureInstant(candidate, fieldName);
    }

    /**
     * Проверяет внутренний токен в constant-time стиле.
     */
    private boolean isProvidedTokenValid(String expectedToken, String providedToken) {
        if (expectedToken == null || providedToken == null) {
            return false;
        }

        return MessageDigest.isEqual(
                expectedToken.trim().getBytes(StandardCharsets.UTF_8),
                providedToken.trim().getBytes(StandardCharsets.UTF_8)
        );
    }

    /**
     * Нормализует и валидирует requestedBy.
     */
    private String normalizeAndValidateRequestedBy(String rawRequestedBy) {
        String requestedBy = rawRequestedBy == null ? "" : rawRequestedBy.trim().toLowerCase(Locale.ROOT);
        if (requestedBy.isBlank()) {
            throw new IllegalArgumentException("requestedBy is required");
        }

        if (requestedBy.length() > requestedByMaxLength) {
            throw new IllegalArgumentException("requestedBy is too long");
        }

        if (!REQUESTED_BY_PATTERN.matcher(requestedBy).matches()) {
            throw new IllegalArgumentException("requestedBy contains unsupported characters");
        }

        return requestedBy;
    }

    /**
     * Ограничивает максимальный TTL impersonation token.
     */
    private void ensureImpersonationTtl(Instant expiresAt) {
        if (impersonationMaxTtlSeconds <= 0) {
            throw new IllegalStateException("user.internal.impersonation.max-ttl-seconds must be positive");
        }

        Instant maxAllowedExpiresAt = clock.instant().plusSeconds(impersonationMaxTtlSeconds);
        if (expiresAt.isAfter(maxAllowedExpiresAt)) {
            throw new IllegalArgumentException("expiresAt exceeds max impersonation TTL");
        }
    }

    /**
     * Проверяет, что delete-доступ не живёт дольше основного impersonation token.
     */
    private void ensureDeleteAccessDoesNotOutliveMainExpiry(Instant deleteAccessExpiresAt, Instant expiresAt) {
        if (deleteAccessExpiresAt != null && deleteAccessExpiresAt.isAfter(expiresAt)) {
            throw new IllegalArgumentException("deleteAccessExpiresAt must be less than or equal to expiresAt");
        }
    }

    /**
     * Извлекает роли пользователя в виде строкового списка для JWT.
     */
    private List<String> extractTokenRoles(AppUser user) {
        List<String> normalizedRoles = new ArrayList<>();

        if (user.getRoles() == null || user.getRoles().getAppUserRole() == null) {
            return normalizedRoles;
        }

        Object rawRoles = user.getRoles().getAppUserRole().get(ROLES_CLAIM);
        if (rawRoles instanceof List<?> list) {
            for (Object item : list) {
                if (item == null) {
                    continue;
                }
                String role = String.valueOf(item).trim().toUpperCase(Locale.ROOT);
                if (role.isBlank()) {
                    continue;
                }
                if (!role.startsWith("ROLE_")) {
                    role = "ROLE_" + role;
                }
                if (!normalizedRoles.contains(role)) {
                    normalizedRoles.add(role);
                }
            }
            return normalizedRoles;
        }

        if (rawRoles != null) {
            String role = String.valueOf(rawRoles).trim().toUpperCase(Locale.ROOT);
            if (!role.isBlank()) {
                normalizedRoles.add(role.startsWith("ROLE_") ? role : "ROLE_" + role);
            }
        }

        return normalizedRoles;
    }

    /**
     * Проверяет policy impersonation для привилегированных пользователей.
     *
     * <p>Возвращает {@code null}, если impersonation разрешён.
     * Иначе возвращает готовый HTTP-ответ с причиной отказа.</p>
     *
     * @param user целевой пользователь
     * @param tokenRoles уже нормализованные роли пользователя
     * @param requestedBy технический идентификатор инициатора
     * @return null, если всё допустимо; иначе ResponseEntity с ошибкой
     */
    private ResponseEntity<?> validatePrivilegedImpersonationTarget(
            AppUser user,
            List<String> tokenRoles,
            String requestedBy
    ) {
        if (allowPrivilegedImpersonationTargets) {
            return null;
        }

        List<String> matchedPrivilegedRoles = resolveMatchedPrivilegedRoles(tokenRoles);
        if (matchedPrivilegedRoles.isEmpty()) {
            return null;
        }

        // Пишем аудит отказа без секрета и без токена.
        log.warn(
                "Impersonation rejected by privileged-target policy: requestedBy={}, userId={}, matchedRoles={}",
                requestedBy,
                user.getId(),
                matchedPrivilegedRoles
        );

        return ResponseEntity.status(403)
                .body(Map.of(ERROR_RESPONSE_KEY, "Impersonation for privileged users is disabled by policy"));
    }

    /**
     * Находит пересечение ролей пользователя с конфигурацией привилегированных ролей.
     *
     * @param tokenRoles роли пользователя в формате `ROLE_*`
     * @return список совпавших привилегированных ролей
     */
    private List<String> resolveMatchedPrivilegedRoles(List<String> tokenRoles) {
        if (tokenRoles == null || tokenRoles.isEmpty()) {
            return List.of();
        }

        List<String> configuredPrivilegedRoles = parsePrivilegedImpersonationRoles();
        if (configuredPrivilegedRoles.isEmpty()) {
            return List.of();
        }

        List<String> matchedRoles = new ArrayList<>();
        for (String tokenRole : tokenRoles) {
            if (configuredPrivilegedRoles.contains(tokenRole) && !matchedRoles.contains(tokenRole)) {
                matchedRoles.add(tokenRole);
            }
        }
        return matchedRoles;
    }

    /**
     * Разбирает и нормализует список привилегированных ролей из конфигурации.
     *
     * @return список ролей в формате `ROLE_*`
     */
    private List<String> parsePrivilegedImpersonationRoles() {
        String rawRoles = privilegedImpersonationRoles == null ? "" : privilegedImpersonationRoles.trim();
        if (rawRoles.isBlank()) {
            return List.of();
        }

        List<String> normalizedRoles = new ArrayList<>();
        for (String rawRole : rawRoles.split(PRIVILEGED_ROLE_SEPARATOR)) {
            String normalizedRole = normalizeRoleName(rawRole);
            if (!normalizedRole.isEmpty() && !normalizedRoles.contains(normalizedRole)) {
                normalizedRoles.add(normalizedRole);
            }
        }
        return normalizedRoles;
    }

    /**
     * Приводит имя роли к единому формату `ROLE_*`.
     *
     * @param rawRole исходное значение из конфига или модели
     * @return нормализованная роль либо пустая строка
     */
    private String normalizeRoleName(String rawRole) {
        String normalizedRole = rawRole == null ? "" : rawRole.trim().toUpperCase(Locale.ROOT);
        if (normalizedRole.isBlank()) {
            return "";
        }
        return normalizedRole.startsWith(ROLE_PREFIX) ? normalizedRole : ROLE_PREFIX + normalizedRole;
    }

    private UUID parseRequiredSessionID(String sessionIDRaw) {
        String trimmed = sessionIDRaw == null ? "" : sessionIDRaw.trim();
        if (trimmed.isBlank()) {
            throw new IllegalArgumentException("sessionId is required");
        }
        try {
            return UUID.fromString(trimmed);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("sessionId is invalid");
        }
    }

    private String requireNormalizedUserEmail(AppUser user) {
        if (user == null || user.getWho() == null || user.getWho().getEmail() == null) {
            throw new IllegalStateException("User email is unavailable");
        }
        String normalized = user.getWho().getEmail().trim().toLowerCase(Locale.ROOT);
        if (normalized.isBlank()) {
            throw new IllegalStateException("User email is unavailable");
        }
        return normalized;
    }

    /**
     * Сериализует внутренний пользовательский контекст для межсервисного использования.
     *
     * <p>Возвращает компактный набор данных, достаточный для внутренних сценариев:
     * <ul>
     *   <li>идентификатор пользователя</li>
     *   <li>имя</li>
     *   <li>safe mode</li>
     *   <li>locked</li>
     *   <li>enabled</li>
     *   <li>email (если доступен)</li>
     * </ul>
     * </p>
     *
     * @param user доменная сущность пользователя
     * @return сериализованный пользовательский контекст
     */
    private Map<String, Object> serializeUserContext(AppUser user) {

        // Создаем структуру ответа.
        Map<String, Object> body = new HashMap<>();

        // Основные атрибуты пользователя.
        body.put("user_id", user.getId() == null ? null : user.getId().toString());
        body.put("name", user.getName());
        body.put("safe_mode", user.isSafeMode());
        body.put("locked", user.isLocked());
        body.put("enabled", user.isEnable());

        // Email включаем только если он реально присутствует.
        if (user.getWho() != null && user.getWho().getEmail() != null && !user.getWho().getEmail().isBlank()) {
            body.put("email", user.getWho().getEmail().trim().toLowerCase(Locale.ROOT));
        }

        return body;
    }

    /**
     * Определяет subject для JWT на основе пользователя.
     *
     * <p>Логика:
     * <ul>
     *   <li>если есть email — используем email как более человеко-понятный subject</li>
     *   <li>если email нет, но есть UUID — используем UUID</li>
     *   <li>если нет ни email, ни UUID — выбрасываем ошибку консистентности</li>
     * </ul>
     * </p>
     *
     * @param user пользователь, для которого формируется токен
     * @return строковый subject для JWT
     */
    private String resolveSubject(AppUser user) {

        // Приоритетно используем email как основной subject.
        if (user.getWho() != null && user.getWho().getEmail() != null && !user.getWho().getEmail().isBlank()) {
            return user.getWho().getEmail().trim().toLowerCase(Locale.ROOT);
        }

        // Если email отсутствует, fallback — UUID пользователя.
        if (user.getId() == null) {
            throw new IllegalStateException("Пользователь не найден");
        }

        return user.getId().toString();
    }

    /**
     * Преобразует {@link Instant} в ISO-8601 строку.
     *
     * <p>Если значение отсутствует, возвращается {@code null}.</p>
     *
     * @param value входное время
     * @return ISO-8601 строка либо null
     */
    private String instantToIso(Instant value) {
        return value == null ? null : value.toString();
    }
}
