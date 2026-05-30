package com.flexikanban.userservice.security.jwt;

import com.flexikanban.userservice.model.AppUser;
import com.flexikanban.userservice.model.Roles;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AccessTokenClaimsFactoryTest {

    private final AccessTokenClaimsFactory accessTokenClaimsFactory = new AccessTokenClaimsFactory();

    @Test
    void buildClaimsNormalizesRolesAndKeepsStableContract() {
        UUID userId = UUID.fromString("00000000-0000-0000-0000-000000000111");

        Map<String, Object> claims = accessTokenClaimsFactory.buildClaims(
                userId,
                true,
                List.of("user", " ROLE_ADMIN ", "role_user")
        );

        assertEquals(userId.toString(), claims.get(AccessTokenClaimsFactory.USER_ID_CLAIM),
                "expected.user_id=%s actual.user_id=%s".formatted(userId, claims.get(AccessTokenClaimsFactory.USER_ID_CLAIM)));
        assertEquals(Boolean.TRUE, claims.get(AccessTokenClaimsFactory.SAFE_MODE_CLAIM),
                "expected.safe_mode=true actual.safe_mode=%s".formatted(claims.get(AccessTokenClaimsFactory.SAFE_MODE_CLAIM)));
        assertEquals(
                List.of("ROLE_USER", "ROLE_ADMIN"),
                claims.get(AccessTokenClaimsFactory.ROLES_CLAIM),
                "expected.roles=[ROLE_USER, ROLE_ADMIN] actual.roles=%s".formatted(claims.get(AccessTokenClaimsFactory.ROLES_CLAIM))
        );
    }

    @Test
    void buildClaimsIncludesSessionIdWhenProvided() {
        UUID userId = UUID.fromString("00000000-0000-0000-0000-000000000121");
        UUID sessionId = UUID.fromString("00000000-0000-0000-0000-000000000122");

        Map<String, Object> claims = accessTokenClaimsFactory.buildClaims(
                userId,
                false,
                List.of("user"),
                sessionId
        );

        assertEquals(sessionId.toString(), claims.get(AccessTokenClaimsFactory.SESSION_ID_CLAIM),
                "expected.session_id=%s actual.session_id=%s".formatted(sessionId, claims.get(AccessTokenClaimsFactory.SESSION_ID_CLAIM)));
        assertEquals(sessionId, accessTokenClaimsFactory.extractSessionId(claims),
                "expected.parsedSessionId=%s actual.parsedSessionId=%s".formatted(sessionId, accessTokenClaimsFactory.extractSessionId(claims)));
    }

    @Test
    void extractRolesFallsBackToDefaultRoleWhenDomainRolesMissing() {
        AppUser user = new AppUser();

        assertEquals(
                List.of(AccessTokenClaimsFactory.DEFAULT_ROLE),
                accessTokenClaimsFactory.extractRoles(user),
                "user without roles must still receive default role"
        );
    }

    @Test
    void extractAuthoritiesReadsLegacyAuthorityMapsAndIgnoresGarbage() {
        List<Object> rawRoles = new ArrayList<>();
        rawRoles.add("user");
        rawRoles.add(Map.of("authority", "ROLE_ADMIN"));
        rawRoles.add(42);
        rawRoles.add(" ");

        Map<String, Object> claims = Map.of(AccessTokenClaimsFactory.ROLES_CLAIM, rawRoles);

        Set<String> authorities = accessTokenClaimsFactory.extractAuthorities(claims).stream()
                .map(Object::toString)
                .collect(java.util.stream.Collectors.toSet());

        assertEquals(
                Set.of("ROLE_USER", "ROLE_ADMIN"),
                authorities,
                "expected.authorities=[ROLE_USER, ROLE_ADMIN] actual.authorities=%s".formatted(authorities)
        );
    }

    @Test
    void extractRolesNormalizesDomainRoleCollection() {
        AppUser user = new AppUser();
        Roles roles = new Roles();
        roles.setAppUserRole(Map.of(AccessTokenClaimsFactory.ROLES_CLAIM, List.of("admin", "ROLE_USER", " ")));
        user.setRoles(roles);

        assertEquals(
                List.of("ROLE_ADMIN", "ROLE_USER"),
                accessTokenClaimsFactory.extractRoles(user),
                "expected.roles=[ROLE_ADMIN, ROLE_USER] actual.roles=%s".formatted(accessTokenClaimsFactory.extractRoles(user))
        );
    }
}
