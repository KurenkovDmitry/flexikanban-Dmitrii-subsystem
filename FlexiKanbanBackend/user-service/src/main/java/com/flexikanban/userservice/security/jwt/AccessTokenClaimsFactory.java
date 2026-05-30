package com.flexikanban.userservice.security.jwt;

import com.flexikanban.userservice.model.AppUser;
import com.flexikanban.userservice.model.Roles;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Центральная фабрика и нормализатор claims для JWT access token.
 *
 * <p>Компонент держит единый контракт access token payload:
 * названия claims, формат ролей и преобразование этих ролей
 * между доменной моделью, Spring Security и сырыми JWT claims.</p>
 */
@Component
public class AccessTokenClaimsFactory {

    /**
     * Имена стандартных custom claims access token.
     */
    public static final String USER_ID_CLAIM = "user_id";
    public static final String SAFE_MODE_CLAIM = "safe_mode";
    public static final String ROLES_CLAIM = "roles";
    public static final String SESSION_ID_CLAIM = "session_id";

    /**
     * Базовая роль, которая должна присутствовать в user access token.
     */
    public static final String DEFAULT_ROLE = "ROLE_USER";

    /**
     * Ключ authority внутри legacy map-представления роли.
     */
    private static final String AUTHORITY_FIELD = "authority";

    /**
     * Канонический префикс Spring Security роли.
     */
    private static final String ROLE_PREFIX = "ROLE_";

    /**
     * Собирает унифицированный payload access token.
     */
    public Map<String, Object> buildClaims(UUID userId, boolean safeMode, Collection<String> roles) {
        return buildClaims(userId, safeMode, roles, null);
    }

    /**
     * Собирает унифицированный payload access token и при необходимости
     * привязывает его к конкретной серверной сессии.
     */
    public Map<String, Object> buildClaims(UUID userId, boolean safeMode, Collection<String> roles, UUID sessionId) {
        UUID requiredUserId = Objects.requireNonNull(userId, "userId");

        Map<String, Object> claims = new LinkedHashMap<>();
        claims.put(USER_ID_CLAIM, requiredUserId.toString());
        claims.put(SAFE_MODE_CLAIM, safeMode);
        // session_id добавляем только для обычных пользовательских access token,
        // чтобы отозванная refresh-сессия могла быстро "погасить" и уже выданный access JWT.
        if (sessionId != null) {
            claims.put(SESSION_ID_CLAIM, sessionId.toString());
        }
        // На выдаче токена default role добавляем намеренно:
        // downstream-сервисы должны видеть минимальный стабильный набор ролей даже у "пустого" пользователя.
        claims.put(ROLES_CLAIM, normalizeRoleNames(roles, true));
        return claims;
    }

    /**
     * Извлекает session_id из JWT claims, если он есть.
     */
    public UUID extractSessionId(Map<String, ?> claims) {
        Object rawSessionId = claims == null ? null : claims.get(SESSION_ID_CLAIM);
        if (rawSessionId == null) {
            return null;
        }

        String normalizedSessionId = String.valueOf(rawSessionId).trim();
        if (normalizedSessionId.isBlank()) {
            return null;
        }

        try {
            return UUID.fromString(normalizedSessionId);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("JWT session_id is invalid", ex);
        }
    }

    /**
     * Извлекает список ролей из доменной модели пользователя.
     */
    public List<String> extractRoles(AppUser appUser) {
        if (appUser == null) {
            return List.of(DEFAULT_ROLE);
        }

        Roles roles = appUser.getRoles();
        if (roles == null || roles.getAppUserRole() == null) {
            return List.of(DEFAULT_ROLE);
        }

        Object rawRoles = roles.getAppUserRole().get(ROLES_CLAIM);
        List<String> roleNames = new ArrayList<>();
        if (rawRoles instanceof Iterable<?> iterable) {
            for (Object item : iterable) {
                if (item != null) {
                    roleNames.add(String.valueOf(item));
                }
            }
        } else if (rawRoles != null) {
            roleNames.add(String.valueOf(rawRoles));
        }

        return normalizeRoleNames(roleNames, true);
    }

    /**
     * Превращает authorities Spring Security в строковый список ролей для токена.
     */
    public List<String> serializeAuthorities(Collection<? extends GrantedAuthority> authorities) {
        List<String> roleNames = new ArrayList<>();
        if (authorities != null) {
            for (GrantedAuthority authority : authorities) {
                if (authority == null || authority.getAuthority() == null) {
                    continue;
                }
                roleNames.add(authority.getAuthority());
            }
        }
        return normalizeRoleNames(roleNames, true);
    }

    /**
     * Восстанавливает authorities из JWT claims.
     *
     * <p>Для чтения claims не добавляем default role автоматически,
     * чтобы legacy токены без roles не получали новые полномочия постфактум.</p>
     */
    public List<SimpleGrantedAuthority> extractAuthorities(Map<String, ?> claims) {
        List<SimpleGrantedAuthority> authorities = new ArrayList<>();
        for (String roleName : extractRoleNamesFromClaims(claims)) {
            authorities.add(new SimpleGrantedAuthority(roleName));
        }
        return authorities;
    }

    /**
     * Извлекает строковые роли из сырых JWT claims.
     */
    public List<String> extractRoleNamesFromClaims(Map<String, ?> claims) {
        Object rawRoles = claims == null ? null : claims.get(ROLES_CLAIM);
        List<String> roleNames = new ArrayList<>();

        if (rawRoles instanceof Iterable<?> iterable) {
            for (Object item : iterable) {
                addClaimRoleIfPresent(roleNames, item);
            }
        } else {
            addClaimRoleIfPresent(roleNames, rawRoles);
        }

        return normalizeRoleNames(roleNames, false);
    }

    /**
     * Добавляет роль из JWT claim, если она представима как authority.
     */
    private void addClaimRoleIfPresent(List<String> roleNames, Object rawRole) {
        Object candidate = rawRole;
        if (rawRole instanceof Map<?, ?> roleMap) {
            // Поддерживаем legacy map-формат ролей, чтобы старые токены не отвалились после унификации claims.
            candidate = roleMap.get(AUTHORITY_FIELD);
        }

        if (candidate instanceof CharSequence authorityValue) {
            roleNames.add(authorityValue.toString());
        }
    }

    /**
     * Приводит роли к стабильному виду `ROLE_*` без дублей.
     */
    private List<String> normalizeRoleNames(Collection<String> rawRoles, boolean addDefaultRoleWhenEmpty) {
        LinkedHashSet<String> normalizedRoles = new LinkedHashSet<>();

        if (rawRoles != null) {
            for (String rawRole : rawRoles) {
                String normalizedRole = normalizeRoleName(rawRole);
                if (normalizedRole != null) {
                    normalizedRoles.add(normalizedRole);
                }
            }
        }

        if (normalizedRoles.isEmpty() && addDefaultRoleWhenEmpty) {
            normalizedRoles.add(DEFAULT_ROLE);
        }

        // LinkedHashSet сохраняет стабильный порядок ролей в токене:
        // это упрощает сравнение payload в тестах и уменьшает "шум" при перевыпуске JWT.
        return List.copyOf(normalizedRoles);
    }

    /**
     * Нормализует одну роль к формату `ROLE_*`.
     */
    private String normalizeRoleName(String rawRole) {
        if (rawRole == null) {
            return null;
        }

        String normalizedRole = rawRole.trim().toUpperCase(Locale.ROOT);
        if (normalizedRole.isBlank()) {
            return null;
        }

        if (!normalizedRole.startsWith(ROLE_PREFIX)) {
            normalizedRole = ROLE_PREFIX + normalizedRole;
        }
        return normalizedRole;
    }
}
