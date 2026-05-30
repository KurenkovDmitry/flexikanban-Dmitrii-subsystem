package com.flexikanban.userservice.web;

import com.flexikanban.userservice.security.OpaqueTokenSupport;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.net.IDN;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Компонент-утилита для централизованной работы с cookie,
 * связанными с refresh token.
 *
 * <p>Основные задачи класса:</p>
 * <ul>
 *   <li>добавление cookie с refresh token в HTTP-ответ;</li>
 *   <li>чтение refresh token из входящего HTTP-запроса;</li>
 *   <li>очистка cookie при logout или инвалидировании сессии;</li>
 *   <li>определение, нужно ли ставить флаг Secure у cookie.</li>
 * </ul>
 *
 * <p>Класс оформлен как Spring {@link Component}, чтобы его можно было
 * переиспользовать из контроллеров, сервисов аутентификации и других частей приложения.</p>
 *
 * <p>Важно:</p>
 * <ul>
 *   <li>cookie создается как {@code HttpOnly}, чтобы JavaScript на клиенте
 *       не мог напрямую прочитать refresh token;</li>
 *   <li>параметр {@code Secure} включается по конфигурации или определяется
 *       автоматически по признакам HTTPS-запроса;</li>
 *   <li>атрибуты {@code SameSite}, {@code Path}, имя cookie, TTL и при необходимости {@code Domain}
 *       берутся из конфигурации;</li>
 *   <li>при {@code SameSite=None} утилита не позволяет создать заведомо битую insecure-cookie.</li>
 * </ul>
 *
 * <p>Этот класс инкапсулирует все детали построения cookie в одном месте,
 * чтобы не размазывать низкоуровневую HTTP-логику по контроллерам.</p>
 */
@Component
@Slf4j
public class CookieUtil {

    /**
     * Имя refresh cookie по умолчанию.
     */
    private static final String DEFAULT_REFRESH_TOKEN_COOKIE = "refreshToken";

    /**
     * Путь refresh cookie по умолчанию.
     */
    private static final String DEFAULT_REFRESH_TOKEN_PATH = "/api/users";

    /**
     * Legacy path, который использовался до расширения cookie на весь `/api/users/*`.
     */
    private static final String DEFAULT_LEGACY_REFRESH_TOKEN_PATH = "/api/users/auth";

    /**
     * Значение SameSite по умолчанию.
     */
    private static final String DEFAULT_SAME_SITE = "Strict";

    /**
     * Значение SameSite=None в каноническом виде.
     */
    private static final String SAME_SITE_NONE = "None";

    /**
     * Refresh token по умолчанию живет 14 дней.
     *
     * <p>Это значение синхронизировано с дефолтным TTL refresh token в security-контуре,
     * чтобы браузер не выбрасывал cookie раньше, чем сам токен истечет в БД.</p>
     */
    private static final Duration DEFAULT_REFRESH_TOKEN_TTL = Duration.ofDays(14);

    /**
     * Заголовок reverse proxy с исходным протоколом клиента.
     */
    private static final String HEADER_X_FORWARDED_PROTO = "X-Forwarded-Proto";

    /**
     * Стандартный заголовок RFC 7239.
     */
    private static final String HEADER_FORWARDED = "Forwarded";

    /**
     * Длина безопасного префикса hash для корреляции cookie в логах.
     */
    private static final int TOKEN_HASH_LOG_PREFIX_LENGTH = 12;

    /**
     * Разделитель нескольких элементов в заголовке Forwarded.
     */
    private static final String FORWARDED_ELEMENT_SEPARATOR = ",";

    /**
     * Разделитель параметров одного элемента Forwarded.
     */
    private static final String FORWARDED_PARAMETER_SEPARATOR = ";";

    /**
     * Допустимые символы имени cookie.
     *
     * <p>Cookie name по RFC должен быть token-подобным и не содержать пробелы,
     * запятые, точки с запятой и другой служебный мусор.</p>
     */
    private static final Pattern COOKIE_NAME_PATTERN = Pattern.compile("^[!#$%&'*+.^_`|~0-9A-Za-z-]+$");

    /**
     * Один доменный label для cookie domain.
     */
    private static final Pattern DOMAIN_LABEL_PATTERN = Pattern.compile("^[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?$");

    /**
     * Имя cookie, в которой хранится refresh token.
     *
     * <p>Это имя должно быть стабильным, так как по нему:</p>
     * <ul>
     *   <li>клиент будет отправлять cookie обратно на сервер;</li>
     *   <li>сервер будет находить нужную cookie среди остальных.</li>
     * </ul>
     */
    private final String refreshTokenCookieName;

    /**
     * Время жизни cookie refresh token.
     *
     * <p>TTL задается из конфигурации и по умолчанию синхронизирован
     * с общим refresh token lifetime.</p>
     */
    private final Duration refreshTokenTtl;

    /**
     * Явное переопределение флага Secure для cookie.
     *
     * <p>Логика такая:</p>
     * <ul>
     *   <li>если значение задано в конфигурации — используется оно;</li>
     *   <li>если не задано — флаг определяется автоматически по запросу/SSL-настройкам.</li>
     * </ul>
     *
     * <p>Используется {@link Boolean}, а не {@code boolean}, чтобы можно было
     * хранить состояние {@code null} = "переопределение не задано".</p>
     */
    private final Boolean secureCookieOverride;

    /**
     * Признак того, что SSL включен на стороне сервера согласно конфигурации Spring.
     *
     * <p>Это запасной ориентир для случаев, когда по самому запросу
     * нельзя надежно понять, HTTPS он или нет.</p>
     */
    private final boolean sslEnabled;

    /**
     * Значение атрибута SameSite для cookie.
     *
     * <p>Обычно используется для снижения риска CSRF-атак и контроля того,
     * в каких сценариях браузер будет отправлять cookie.</p>
     */
    private final String sameSite;

    /**
     * HTTP path, на который будет ограничена отправка cookie браузером.
     *
     * <p>Это полезно для уменьшения области видимости refresh token cookie:
     * браузер будет прикладывать ее только к запросам, путь которых
     * совпадает с указанным префиксом.</p>
     */
    private final String refreshTokenPath;

    /**
     * Legacy path-ы, которые нужно подчистить при чтении/установке refresh cookie.
     */
    private final List<String> legacyRefreshTokenPaths;

    /**
     * Необязательный Domain-атрибут cookie.
     *
     * <p>Если значение не задано, браузер использует host-only cookie,
     * то есть cookie будет привязана к точному хосту ответа.</p>
     */
    private final String refreshTokenDomain;

    /**
     * Конструктор компонента с загрузкой параметров из конфигурации приложения.
     *
     * <p>Параметры:</p>
     * <ul>
     *   <li>{@code app.cookies.secure} — явное переопределение Secure-флага;</li>
     *   <li>{@code server.ssl.enabled} — включен ли SSL на сервере;</li>
     *   <li>{@code app.cookies.same-site} — значение атрибута SameSite;</li>
     *   <li>{@code app.cookies.refresh-token-path} — path для refresh token cookie;</li>
     *   <li>{@code app.cookies.name} — имя cookie;</li>
     *   <li>{@code app.cookies.domain} — необязательный Domain-атрибут;</li>
     *   <li>{@code app.cookies.refresh-token-max-age-ms} — TTL cookie.</li>
     * </ul>
     *
     * <p>Если часть параметров не задана, используются безопасные или ожидаемые значения по умолчанию.</p>
     *
     * @param secureOverride строковое значение переопределения Secure-флага
     * @param sslEnabled признак включенного SSL из конфигурации сервера
     * @param sameSite значение SameSite для cookie
     * @param refreshTokenPath path для refresh token cookie
     * @param refreshTokenCookieName имя cookie
     * @param refreshTokenDomain domain-атрибут cookie
     * @param refreshTokenTtlMs TTL cookie в миллисекундах
     */
    @Autowired
    public CookieUtil(@Value("${app.cookies.secure:}") String secureOverride,
                      @Value("${server.ssl.enabled:false}") boolean sslEnabled,
                      @Value("${app.cookies.same-site:Strict}") String sameSite,
                      @Value("${app.cookies.refresh-token-path:/api/users}") String refreshTokenPath,
                      @Value("${app.cookies.legacy-refresh-token-paths:/api/users/auth}") String legacyRefreshTokenPaths,
                      @Value("${app.cookies.name:refreshToken}") String refreshTokenCookieName,
                      @Value("${app.cookies.domain:}") String refreshTokenDomain,
                      @Value("${app.cookies.refresh-token-max-age-ms:${jwt.refresh-token.expiration-ms:1209600000}}") long refreshTokenTtlMs) {
        this(
                parseSecureCookieOverride(secureOverride),
                sslEnabled,
                normalizeSameSite(sameSite),
                normalizeRefreshTokenPath(refreshTokenPath),
                normalizeLegacyRefreshTokenPaths(legacyRefreshTokenPaths, normalizeRefreshTokenPath(refreshTokenPath)),
                normalizeCookieName(refreshTokenCookieName),
                normalizeCookieDomain(refreshTokenDomain),
                normalizeRefreshTokenTtl(refreshTokenTtlMs)
        );
    }

    /**
     * Упрощенный конструктор для unit-тестов.
     *
     * <p>Оставляем его package-private, чтобы тесты могли задавать только важные параметры,
     * а production-код продолжал ходить через конфигурацию Spring.</p>
     */
    CookieUtil(String secureOverride,
               boolean sslEnabled,
               String sameSite,
               String refreshTokenPath) {
        this(
                parseSecureCookieOverride(secureOverride),
                sslEnabled,
                normalizeSameSite(sameSite),
                normalizeRefreshTokenPath(refreshTokenPath),
                normalizeLegacyRefreshTokenPaths(DEFAULT_LEGACY_REFRESH_TOKEN_PATH, normalizeRefreshTokenPath(refreshTokenPath)),
                DEFAULT_REFRESH_TOKEN_COOKIE,
                null,
                DEFAULT_REFRESH_TOKEN_TTL
        );
    }

    CookieUtil(String secureOverride,
               boolean sslEnabled,
               String sameSite,
               String refreshTokenPath,
               String refreshTokenCookieName,
               String refreshTokenDomain,
               long refreshTokenTtlMs) {
        this(
                parseSecureCookieOverride(secureOverride),
                sslEnabled,
                normalizeSameSite(sameSite),
                normalizeRefreshTokenPath(refreshTokenPath),
                normalizeLegacyRefreshTokenPaths(DEFAULT_LEGACY_REFRESH_TOKEN_PATH, normalizeRefreshTokenPath(refreshTokenPath)),
                normalizeCookieName(refreshTokenCookieName),
                normalizeCookieDomain(refreshTokenDomain),
                normalizeRefreshTokenTtl(refreshTokenTtlMs)
        );
    }

    /**
     * Приватный конструктор принимает уже нормализованные и проверенные значения.
     */
    private CookieUtil(Boolean secureCookieOverride,
                       boolean sslEnabled,
                       String sameSite,
                       String refreshTokenPath,
                       List<String> legacyRefreshTokenPaths,
                       String refreshTokenCookieName,
                       String refreshTokenDomain,
                       Duration refreshTokenTtl) {

        // Явное secure=false вместе с SameSite=None всегда ведет к битому Set-Cookie,
        // поэтому такую конфигурацию лучше остановить на старте.
        if (SAME_SITE_NONE.equals(sameSite) && Boolean.FALSE.equals(secureCookieOverride)) {
            throw new IllegalArgumentException("SameSite=None требует Secure cookie");
        }

        this.secureCookieOverride = secureCookieOverride;
        this.sslEnabled = sslEnabled;
        this.sameSite = sameSite;
        this.refreshTokenPath = refreshTokenPath;
        this.legacyRefreshTokenPaths = List.copyOf(legacyRefreshTokenPaths);
        this.refreshTokenCookieName = refreshTokenCookieName;
        this.refreshTokenDomain = refreshTokenDomain;
        this.refreshTokenTtl = refreshTokenTtl;
    }

    /**
     * Добавляет в HTTP-ответ cookie с refresh token.
     *
     * <p>Метод строит cookie с заданным временем жизни {@link #refreshTokenTtl}
     * и добавляет ее в заголовок {@code Set-Cookie} ответа.</p>
     *
     * <p>Обычно вызывается после успешного логина, refresh-операции
     * или перевыпуска refresh token.</p>
     *
     * @param request входящий HTTP-запрос, нужен для определения Secure-флага
     * @param response HTTP-ответ, в который будет добавлен заголовок Set-Cookie
     * @param token значение refresh token
     */
    public void addRefreshTokenCookie(HttpServletRequest request, HttpServletResponse response, String token) {

        // Формируем cookie и добавляем ее как HTTP-заголовок Set-Cookie.
        String validatedToken = requireCookieValue(token);
        expireLegacyRefreshTokenCookies(request, response);
        response.addHeader(HttpHeaders.SET_COOKIE, buildRefreshTokenCookie(request, validatedToken, refreshTokenTtl).toString());
    }

    /**
     * Извлекает refresh token из cookie входящего HTTP-запроса.
     *
     * <p>Метод последовательно перебирает все cookie из запроса и ищет ту,
     * у которой имя совпадает с {@link #refreshTokenCookieName}.</p>
     *
     * @param request входящий HTTP-запрос
     * @return значение refresh token, если cookie найдена; иначе {@code null}
     */
    public String getRefreshTokenFromCookie(HttpServletRequest request) {

        // Если у запроса вообще нет cookie, сразу возвращаем null.
        if (request.getCookies() == null) return null;

        // Во время миграции path/domain в браузере могут временно жить несколько
        // одноимённых cookie. Тогда браузер присылает их пачкой, а у request-level API
        // уже нет информации об исходном Path. В качестве best-effort эвристики
        // берём последнее непустое значение: современные браузеры обычно отправляют
        // более специфичный legacy Path раньше, а актуальную широкую cookie позже.
        List<String> presentedRefreshTokens = new ArrayList<>();
        for (Cookie cookie : request.getCookies()) {
            if (refreshTokenCookieName.equals(cookie.getName())) {
                if (StringUtils.hasText(cookie.getValue())) {
                    presentedRefreshTokens.add(cookie.getValue());
                }
            }
        }

        if (presentedRefreshTokens.isEmpty()) {
            return null;
        }

        if (presentedRefreshTokens.size() > 1) {
            log.warn(
                    "Multiple refresh token cookies received: name={}, count={}, tokenHashPrefixes={}, chosenTokenHashPrefix={}",
                    refreshTokenCookieName,
                    presentedRefreshTokens.size(),
                    presentedRefreshTokens.stream().map(this::tokenHashPrefix).toList(),
                    tokenHashPrefix(presentedRefreshTokens.get(presentedRefreshTokens.size() - 1))
            );
        }

        return presentedRefreshTokens.get(presentedRefreshTokens.size() - 1);
    }

    /**
     * Очищает refresh token cookie в HTTP-ответе.
     *
     * <p>Технически удаление cookie делается через отправку новой cookie
     * с тем же именем и тем же path, но с пустым значением и временем жизни 0.</p>
     *
     * <p>Обычно вызывается при logout, отзыве refresh token или очистке сессии.</p>
     *
     * @param request входящий HTTP-запрос, нужен для консистентного определения Secure-флага
     * @param response HTTP-ответ, в который будет добавлен заголовок Set-Cookie для удаления cookie
     */
    public void clearRefreshTokenCookie(HttpServletRequest request, HttpServletResponse response) {

        // Создаем "обнуляющую" cookie с пустым значением и maxAge = 0.
        expireLegacyRefreshTokenCookies(request, response);
        response.addHeader(HttpHeaders.SET_COOKIE, buildRefreshTokenCookie(request, "", Duration.ZERO).toString());
    }

    /**
     * Строит объект {@link ResponseCookie} для refresh token.
     *
     * <p>Метод централизует общие параметры cookie:</p>
     * <ul>
     *   <li>имя cookie;</li>
     *   <li>значение token;</li>
     *   <li>{@code HttpOnly=true};</li>
     *   <li>{@code Secure} по результату вычисления;</li>
     *   <li>{@code Path};</li>
     *   <li>{@code SameSite};</li>
     *   <li>{@code Max-Age}.</li>
     * </ul>
     *
     * @param request входящий HTTP-запрос
     * @param token значение cookie
     * @param maxAge время жизни cookie
     * @return готовый объект {@link ResponseCookie}
     */
    private ResponseCookie buildRefreshTokenCookie(HttpServletRequest request, String token, Duration maxAge) {
        return buildRefreshTokenCookie(request, token, maxAge, refreshTokenPath);
    }

    private ResponseCookie buildRefreshTokenCookie(HttpServletRequest request, String token, Duration maxAge, String path) {
        boolean secureCookie = resolveSecureCookie(request);

        // Браузеры игнорируют SameSite=None без Secure, поэтому не создаем
        // заведомо битую cookie, если запрос/конфиг не подтверждают HTTPS.
        if (SAME_SITE_NONE.equals(sameSite) && !secureCookie) {
            throw new IllegalStateException("SameSite=None требует Secure cookie");
        }

        ResponseCookie.ResponseCookieBuilder cookieBuilder = ResponseCookie.from(refreshTokenCookieName, token)

                // Делаем cookie недоступной из JavaScript.
                .httpOnly(true)

                // Определяем, нужно ли ставить флаг Secure.
                .secure(secureCookie)

                // Ограничиваем область отправки cookie по path.
                .path(path)

                // Проставляем SameSite-политику.
                .sameSite(sameSite)

                // Устанавливаем срок жизни cookie.
                .maxAge(maxAge);

        // Domain добавляем только при явной конфигурации, чтобы по умолчанию
        // оставалась более узкая и безопасная host-only cookie.
        if (refreshTokenDomain != null) {
            cookieBuilder.domain(refreshTokenDomain);
        }

        return cookieBuilder.build();
    }

    private void expireLegacyRefreshTokenCookies(HttpServletRequest request, HttpServletResponse response) {
        for (String legacyRefreshTokenPath : legacyRefreshTokenPaths) {
            response.addHeader(
                    HttpHeaders.SET_COOKIE,
                    buildRefreshTokenCookie(request, "", Duration.ZERO, legacyRefreshTokenPath).toString()
            );
        }
    }

    /**
     * Определяет, нужно ли ставить флаг Secure для cookie.
     *
     * <p>Порядок принятия решения:</p>
     * <ol>
     *   <li>если есть явное переопределение из конфигурации — используем его;</li>
     *   <li>если request == null — опираемся на {@code server.ssl.enabled};</li>
     *   <li>если {@link HttpServletRequest#isSecure()} == true — считаем соединение HTTPS;</li>
     *   <li>если заголовок {@code X-Forwarded-Proto} указывает на HTTPS — включаем Secure;</li>
     *   <li>если в заголовке {@code Forwarded} найден параметр {@code proto=https} — включаем Secure;</li>
     *   <li>иначе возвращаем значение {@code sslEnabled}.</li>
     * </ol>
     *
     * <p>Такой подход полезен для работы за reverse proxy / load balancer,
     * где само приложение может видеть внутренний HTTP, но внешний клиент
     * общается с системой по HTTPS.</p>
     *
     * @param request входящий HTTP-запрос
     * @return {@code true}, если cookie должна быть Secure; иначе {@code false}
     */
    private boolean resolveSecureCookie(HttpServletRequest request) {

        // 1. Если администратор явно задал значение через конфиг — используем его без дополнительной логики.
        if (secureCookieOverride != null) {
            return secureCookieOverride;
        }

        // 2. Если request отсутствует, опираемся только на конфигурацию SSL.
        if (request == null) {
            return sslEnabled;
        }

        // 3. Если контейнер/сервер уже пометил запрос как secure — этого достаточно.
        if (request.isSecure()) {
            return true;
        }

        // 4. Частый случай при работе через reverse proxy:
        // заголовок X-Forwarded-Proto сообщает исходный протокол клиента.
        if (isHttps(request.getHeader(HEADER_X_FORWARDED_PROTO))) {
            return true;
        }

        // 5. Пытаемся разобрать стандартный заголовок Forwarded.
        String forwarded = request.getHeader(HEADER_FORWARDED);

        // Если заголовок отсутствует, используем запасной конфигурационный вариант.
        if (!StringUtils.hasText(forwarded)) {
            return sslEnabled;
        }

        // ВАЖНО:
        // Строка Forwarded может содержать несколько элементов, например:
        // for=1.2.3.4;proto=https, for=10.0.0.1;proto=http
        // Разбор вынесен в helper, чтобы не размазывать логику RFC 7239 по методу.
        return isHttps(extractForwardedProto(forwarded)) || sslEnabled;
    }

    /**
     * Проверяет, означает ли входная строка протокол HTTPS.
     *
     * <p>Метод нужен для разбора значений из заголовков:</p>
     * <ul>
     *   <li>{@code X-Forwarded-Proto}</li>
     *   <li>{@code Forwarded: proto=...}</li>
     * </ul>
     *
     * <p>Особенности обработки:</p>
     * <ul>
     *   <li>пустые и null-значения считаются не-HTTPS;</li>
     *   <li>если в заголовке передано несколько значений через запятую,
     *       берется первое;</li>
     *   <li>если значение заключено в кавычки, кавычки удаляются;</li>
     *   <li>сравнение выполняется без учета регистра.</li>
     * </ul>
     *
     * @param rawValue сырое значение протокола из HTTP-заголовка
     * @return {@code true}, если значение означает HTTPS; иначе {@code false}
     */
    private boolean isHttps(String rawValue) {

        // Пустое значение не может означать HTTPS.
        if (!StringUtils.hasText(rawValue)) {
            return false;
        }

        // Если заголовок содержит несколько значений, берем только первое.
        String value = rawValue.split(",")[0].trim();

        // Если значение обернуто в кавычки, удаляем их.
        if (value.startsWith("\"") && value.endsWith("\"") && value.length() > 1) {
            value = value.substring(1, value.length() - 1);
        }

        // Возвращаем true только для точного значения "https" без учета регистра.
        return "https".equalsIgnoreCase(value);
    }

    /**
     * Возвращает первое значение proto из стандартного заголовка Forwarded.
     *
     * <p>Поддерживается самый частый production-сценарий: несколько forwarded-элементов,
     * разделенных запятыми, где внутри каждого лежат параметры вида `proto=https`.</p>
     */
    private String extractForwardedProto(String forwardedHeader) {
        if (!StringUtils.hasText(forwardedHeader)) {
            return null;
        }

        for (String element : forwardedHeader.split(FORWARDED_ELEMENT_SEPARATOR)) {
            for (String parameter : element.split(FORWARDED_PARAMETER_SEPARATOR)) {
                String trimmedParameter = parameter.trim();
                int equalsIndex = trimmedParameter.indexOf('=');

                if (equalsIndex <= 0 || equalsIndex == trimmedParameter.length() - 1) {
                    continue;
                }

                String parameterName = trimmedParameter.substring(0, equalsIndex).trim();
                if ("proto".equalsIgnoreCase(parameterName)) {
                    return trimmedParameter.substring(equalsIndex + 1).trim();
                }
            }
        }

        return null;
    }

    /**
     * Валидирует значение refresh token перед записью в cookie.
     */
    private String requireCookieValue(String token) {
        if (!StringUtils.hasText(token)) {
            throw new IllegalArgumentException("Refresh token cookie не должна создаваться с пустым значением");
        }
        return token;
    }

    private String tokenHashPrefix(String rawToken) {
        String tokenHash = OpaqueTokenSupport.sha256Hex(rawToken);
        return tokenHash.substring(0, Math.min(TOKEN_HASH_LOG_PREFIX_LENGTH, tokenHash.length()));
    }

    /**
     * Нормализует значение app.cookies.secure.
     */
    private static Boolean parseSecureCookieOverride(String secureOverride) {
        if (!StringUtils.hasText(secureOverride)) {
            return null;
        }

        String normalizedValue = secureOverride.trim();
        if ("true".equalsIgnoreCase(normalizedValue)) {
            return true;
        }
        if ("false".equalsIgnoreCase(normalizedValue)) {
            return false;
        }
        throw new IllegalArgumentException("app.cookies.secure должен быть true, false или пустым");
    }

    /**
     * Нормализует SameSite в канонический вид.
     */
    private static String normalizeSameSite(String sameSite) {
        if (!StringUtils.hasText(sameSite)) {
            return DEFAULT_SAME_SITE;
        }

        String normalizedValue = sameSite.trim();
        if ("strict".equalsIgnoreCase(normalizedValue)) {
            return "Strict";
        }
        if ("lax".equalsIgnoreCase(normalizedValue)) {
            return "Lax";
        }
        if ("none".equalsIgnoreCase(normalizedValue)) {
            return SAME_SITE_NONE;
        }
        throw new IllegalArgumentException("app.cookies.same-site должен быть Strict, Lax или None");
    }

    /**
     * Проверяет path cookie.
     */
    private static String normalizeRefreshTokenPath(String refreshTokenPath) {
        if (!StringUtils.hasText(refreshTokenPath)) {
            return DEFAULT_REFRESH_TOKEN_PATH;
        }

        String normalizedPath = refreshTokenPath.trim();
        if (!normalizedPath.startsWith("/")) {
            throw new IllegalArgumentException("app.cookies.refresh-token-path должен начинаться с '/'");
        }
        return normalizedPath;
    }

    private static List<String> normalizeLegacyRefreshTokenPaths(String legacyRefreshTokenPaths, String refreshTokenPath) {
        LinkedHashSet<String> normalizedPaths = new LinkedHashSet<>();
        String source = StringUtils.hasText(legacyRefreshTokenPaths)
                ? legacyRefreshTokenPaths
                : DEFAULT_LEGACY_REFRESH_TOKEN_PATH;

        for (String rawPath : source.split(",")) {
            String normalizedPath = normalizeRefreshTokenPath(rawPath);
            if (!normalizedPath.equals(refreshTokenPath)) {
                normalizedPaths.add(normalizedPath);
            }
        }

        return List.copyOf(normalizedPaths);
    }

    /**
     * Проверяет имя cookie.
     */
    private static String normalizeCookieName(String refreshTokenCookieName) {
        if (!StringUtils.hasText(refreshTokenCookieName)) {
            return DEFAULT_REFRESH_TOKEN_COOKIE;
        }

        String normalizedName = refreshTokenCookieName.trim();
        if (!COOKIE_NAME_PATTERN.matcher(normalizedName).matches()) {
            throw new IllegalArgumentException("app.cookies.name содержит недопустимые символы");
        }
        return normalizedName;
    }

    /**
     * Проверяет и канонизирует Domain-атрибут cookie.
     */
    private static String normalizeCookieDomain(String refreshTokenDomain) {
        if (!StringUtils.hasText(refreshTokenDomain)) {
            return null;
        }

        String normalizedDomain = refreshTokenDomain.trim();
        if (normalizedDomain.startsWith(".")) {
            normalizedDomain = normalizedDomain.substring(1);
        }
        if (normalizedDomain.isBlank()) {
            return null;
        }

        String asciiDomain;
        try {
            asciiDomain = IDN.toASCII(normalizedDomain, IDN.USE_STD3_ASCII_RULES);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("app.cookies.domain имеет некорректный формат");
        }

        String lowerCaseDomain = asciiDomain.toLowerCase(Locale.ROOT);
        if (lowerCaseDomain.endsWith(".") || lowerCaseDomain.contains("..")) {
            throw new IllegalArgumentException("app.cookies.domain имеет некорректный формат");
        }

        for (String label : lowerCaseDomain.split("\\.")) {
            if (!DOMAIN_LABEL_PATTERN.matcher(label).matches()) {
                throw new IllegalArgumentException("app.cookies.domain имеет некорректный формат");
            }
        }

        return lowerCaseDomain;
    }

    /**
     * Проверяет TTL cookie.
     */
    private static Duration normalizeRefreshTokenTtl(long refreshTokenTtlMs) {
        if (refreshTokenTtlMs <= 0) {
            throw new IllegalArgumentException("app.cookies.refresh-token-max-age-ms должен быть положительным");
        }
        return Duration.ofMillis(refreshTokenTtlMs);
    }
}
