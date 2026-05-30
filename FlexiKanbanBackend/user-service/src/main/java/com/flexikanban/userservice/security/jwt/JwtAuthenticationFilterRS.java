package com.flexikanban.userservice.security.jwt;

import com.flexikanban.userservice.service.RefreshTokenService;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jws;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

/**
 * Фильтр аутентификации на основе JWT (RS — RSA-подпись).
 *
 * <p>Назначение:
 * перехватывает каждый HTTP-запрос и пытается извлечь JWT access token
 * из заголовка Authorization. Если токен валиден — устанавливает
 * аутентификацию пользователя в SecurityContext.</p>
 *
 * <p>Как работает:
 * <ol>
 *   <li>Извлекает токен из заголовка Authorization</li>
 *   <li>Проверяет и парсит токен через JwtTokenProviderRS</li>
 *   <li>Проверяет, что в токене есть корректный subject</li>
 *   <li>Восстанавливает роли из claims токена</li>
 *   <li>Сохраняет готовую Authentication в SecurityContextHolder</li>
 * </ol>
 * </p>
 *
 * <p>Важно:
 * <ul>
 *   <li>Фильтр не прерывает запрос при невалидном токене</li>
 *   <li>Авторизация остаётся "optional" — downstream решает, нужен ли пользователь</li>
 *   <li>Полный токен никогда не попадает в лог</li>
 * </ul>
 * </p>
 */
@Slf4j
public class JwtAuthenticationFilterRS extends OncePerRequestFilter {

    /**
     * Request-атрибут с UUID текущей access-сессии.
     *
     * <p>Нужен downstream-контроллерам, когда они перевыпускают access token
     * и должны сохранить ту же session-привязку.</p>
     */
    public static final String ACCESS_SESSION_ID_REQUEST_ATTRIBUTE =
            JwtAuthenticationFilterRS.class.getName() + ".accessSessionId";

    /**
     * Имя HTTP-заголовка с Bearer-токеном.
     */
    private static final String AUTHORIZATION_HEADER = "Authorization";

    /**
     * Префикс Bearer-схемы в заголовке Authorization.
     */
    private static final String BEARER_PREFIX = "Bearer ";

    /**
     * Провайдер для работы с JWT:
     * - валидация подписи
     * - парсинг claims
     */
    private final JwtTokenProviderRS jwtTokenProviderRS;

    /**
     * Фабрика, которая приводит roles claim к единому security-представлению.
     */
    private final AccessTokenClaimsFactory accessTokenClaimsFactory;

    /**
     * Сервис проверки серверного состояния refresh-сессии,
     * к которой привязан access token.
     */
    private final RefreshTokenService refreshTokenService;

    /**
     * Конструктор фильтра.
     *
     * @param jwtTokenProviderRS сервис для работы с JWT токенами
     * @param accessTokenClaimsFactory фабрика нормализации roles/access-token claims
     */
    public JwtAuthenticationFilterRS(
            JwtTokenProviderRS jwtTokenProviderRS,
            AccessTokenClaimsFactory accessTokenClaimsFactory,
            RefreshTokenService refreshTokenService
    ) {
        this.jwtTokenProviderRS = jwtTokenProviderRS;
        this.accessTokenClaimsFactory = accessTokenClaimsFactory;
        this.refreshTokenService = refreshTokenService;
    }

    /**
     * Основной метод фильтра, вызывается один раз на каждый HTTP-запрос.
     *
     * @param request HTTP-запрос
     * @param response HTTP-ответ
     * @param filterChain цепочка фильтров Spring Security
     *
     * @throws ServletException ошибка сервлета
     * @throws IOException ошибка ввода/вывода
     */
    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain)
            throws ServletException, IOException {
        // На всякий случай сбрасываем прошлое значение атрибута:
        // у каждого запроса должен быть только свой session_id.
        request.removeAttribute(ACCESS_SESSION_ID_REQUEST_ATTRIBUTE);

        // Пытаемся извлечь access token из запроса.
        String token = resolveAccessToken(request);

        // Если токен присутствует — пробуем его обработать.
        if (token != null) {
            try {

                // Парсим и валидируем токен:
                // подпись, issuer, audience, срок жизни и прочие базовые ограничения.
                Jws<Claims> claimsJws = jwtTokenProviderRS.parse(token);

                // Получаем и валидируем subject.
                String username = requireSubject(claimsJws.getBody());

                // Если access token привязан к session_id,
                // дополнительно убеждаемся, что соответствующая refresh-сессия ещё жива.
                UUID sessionId = accessTokenClaimsFactory.extractSessionId(claimsJws.getBody());
                if (sessionId != null) {
                    ensureAccessSessionIsActive(username, sessionId);
                    request.setAttribute(ACCESS_SESSION_ID_REQUEST_ATTRIBUTE, sessionId);
                }

                // Собираем аутентификацию из subject и roles claim.
                Authentication auth = buildAuthentication(username, claimsJws.getBody(), request);

                // Устанавливаем новый security context атомарно,
                // чтобы downstream-код видел уже полностью собранную аутентификацию.
                var securityContext = SecurityContextHolder.createEmptyContext();
                securityContext.setAuthentication(auth);
                SecurityContextHolder.setContext(securityContext);

            } catch (JwtException | IllegalArgumentException e) {

                // Ошибка токена:
                // - неверная подпись
                // - истек срок
                // - поврежден
                // - не содержит обязательный subject
                //
                // ВАЖНО:
                // мы НЕ прерываем выполнение, просто очищаем контекст
                // и даем системе дальше обработать запрос как неаутентифицированный.
                SecurityContextHolder.clearContext();

                // Полный токен в лог никогда не пишем,
                // чтобы логи не превращались в хранилище чувствительных данных.
                if (log.isDebugEnabled()) {
                    log.debug(
                            "JWT authentication skipped: method={}, path={}, reason={}",
                            request.getMethod(),
                            request.getRequestURI(),
                            e.getClass().getSimpleName()
                    );
                }
            }
        }

        // Передаем управление следующему фильтру в цепочке.
        filterChain.doFilter(request, response);
    }

    /**
     * Проверяет, что access token не оторвался от уже удалённой сессии.
     */
    private void ensureAccessSessionIsActive(String username, UUID sessionId) {
        if (!refreshTokenService.isAccessSessionActive(username, sessionId)) {
            throw new IllegalArgumentException("JWT session is inactive");
        }
    }

    /**
     * Извлекает JWT access token из заголовка Authorization.
     *
     * <p>Ожидаемый формат заголовка:
     * Authorization: Bearer &lt;token&gt;</p>
     *
     * @param request HTTP-запрос
     * @return строка токена без префикса Bearer или null, если токен отсутствует
     */
    private String resolveAccessToken(HttpServletRequest request) {

        // Получаем значение заголовка Authorization.
        String bearerToken = request.getHeader(AUTHORIZATION_HEADER);

        // Проверяем:
        // 1. Заголовок существует
        // 2. Начинается с Bearer-префикса
        if (bearerToken != null && bearerToken.startsWith(BEARER_PREFIX)) {

            // Отрезаем префикс и дополнительно нормализуем хвост.
            String normalizedToken = bearerToken.substring(BEARER_PREFIX.length()).trim();
            return normalizedToken.isEmpty() ? null : normalizedToken;
        }

        // Если токена нет или формат неправильный — возвращаем null.
        return null;
    }

    /**
     * Собирает Authentication с восстановленными authorities из JWT claims.
     */
    private Authentication buildAuthentication(String username, Claims claims, HttpServletRequest request) {

        // Восстанавливаем роли прямо из access token,
        // чтобы downstream-код видел тот же security-контекст, который был выдан при логине.
        // Здесь сознательно не идём в БД: access token уже считается самодостаточным снимком прав на время своей жизни.
        UsernamePasswordAuthenticationToken authentication = new UsernamePasswordAuthenticationToken(
                username,
                null,
                accessTokenClaimsFactory.extractAuthorities(claims)
        );

        // Добавляем технические детали HTTP-запроса:
        // IP, session id и прочий контекст, который Spring умеет подцепить сам.
        authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
        return authentication;
    }

    /**
     * Проверяет, что JWT действительно содержит осмысленный subject.
     */
    private String requireSubject(Claims claims) {
        String subject = claims == null ? null : claims.getSubject();
        String normalizedSubject = subject == null ? "" : subject.trim();
        if (normalizedSubject.isBlank()) {
            throw new IllegalArgumentException("JWT subject is missing");
        }
        return normalizedSubject;
    }
}
