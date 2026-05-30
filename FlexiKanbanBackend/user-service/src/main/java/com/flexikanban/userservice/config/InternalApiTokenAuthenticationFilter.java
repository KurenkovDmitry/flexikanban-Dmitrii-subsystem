package com.flexikanban.userservice.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * Фильтр, который защищает internal API по заголовку {@code X-Internal-Token}.
 *
 * <p>Здесь специально вынесена проверка на уровень security chain,
 * чтобы новые internal endpoint-ы не оставались случайно публичными
 * только потому, что кто-то забыл вручную вызвать проверку в контроллере.</p>
 */
final class InternalApiTokenAuthenticationFilter extends OncePerRequestFilter {

    /**
     * Имя заголовка, в котором ожидается внутренний сервисный токен.
     */
    static final String INTERNAL_API_TOKEN_HEADER = "X-Internal-Token";

    /**
     * Техническое имя principal, которое кладётся в SecurityContext
     * после успешной проверки internal токена.
     */
    private static final String INTERNAL_API_PRINCIPAL = "internal-api";

    /**
     * Внутренняя роль, которая помечает прошедший проверку запрос
     * как доверенный сервисный вызов.
     */
    private static final String INTERNAL_API_ROLE = "ROLE_INTERNAL";

    /**
     * Ожидаемое значение токена из конфигурации сервиса.
     *
     * <p>Сразу trim-им значение, чтобы убрать случайные пробелы в env/config.</p>
     */
    private final String configuredToken;

    /**
     * @param configuredToken токен из application.yml / env
     */
    InternalApiTokenAuthenticationFilter(String configuredToken) {
        this.configuredToken = configuredToken == null ? "" : configuredToken.trim();
    }

    /**
     * Основная логика фильтра.
     *
     * <p>Порядок действий такой:
     * <ol>
     *   <li>проверяем, что internal token вообще настроен;</li>
     *   <li>считываем токен из заголовка запроса;</li>
     *   <li>сравниваем его в constant-time режиме;</li>
     *   <li>если всё корректно — помечаем запрос как аутентифицированный;</li>
     *   <li>если нет — сразу возвращаем 403 или 503.</li>
     * </ol>
     * </p>
     */
    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {

        // Если токен не настроен на стороне сервиса,
        // internal API нельзя считать готовым к работе.
        if (configuredToken.isBlank()) {
            writeError(response, HttpServletResponse.SC_SERVICE_UNAVAILABLE, "Internal API token is not configured");
            return;
        }

        // Читаем токен из HTTP-заголовка запроса.
        String providedToken = request.getHeader(INTERNAL_API_TOKEN_HEADER);

        // Если токен отсутствует или не совпадает,
        // сразу запрещаем доступ к internal endpoint-у.
        if (!isTokenValid(providedToken)) {
            writeError(response, HttpServletResponse.SC_FORBIDDEN, "Forbidden");
            return;
        }

        // Если токен валиден, явно создаём техническую аутентификацию
        // и помещаем её в SecurityContext для текущего запроса.
        UsernamePasswordAuthenticationToken authentication =
                new UsernamePasswordAuthenticationToken(
                        INTERNAL_API_PRINCIPAL,
                        null,
                        AuthorityUtils.createAuthorityList(INTERNAL_API_ROLE)
                );
        SecurityContextHolder.getContext().setAuthentication(authentication);

        // Передаём выполнение дальше по стандартной цепочке фильтров.
        filterChain.doFilter(request, response);
    }

    /**
     * Проверяет токен в constant-time режиме.
     *
     * <p>Такое сравнение чуть лучше обычного equals,
     * потому что уменьшает риск утечки по таймингам для секретных строк.</p>
     *
     * @param providedToken токен из запроса
     * @return true, если токен совпал; иначе false
     */
    private boolean isTokenValid(String providedToken) {
        if (providedToken == null) {
            return false;
        }
        return MessageDigest.isEqual(
                configuredToken.getBytes(StandardCharsets.UTF_8),
                providedToken.trim().getBytes(StandardCharsets.UTF_8)
        );
    }

    /**
     * Возвращает унифицированный JSON-ответ об ошибке security-проверки.
     *
     * @param response HTTP-ответ
     * @param status HTTP-статус
     * @param message текст ошибки
     */
    private void writeError(HttpServletResponse response, int status, String message) throws IOException {

        // На всякий случай очищаем security-контекст,
        // чтобы в ответе не осталось случайной аутентификации.
        SecurityContextHolder.clearContext();

        // Формируем короткий JSON-ответ,
        // чтобы клиент видел ту же ошибочную модель, что и в REST-контроллерах.
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write("{\"error\":\"" + message + "\"}");
    }
}
