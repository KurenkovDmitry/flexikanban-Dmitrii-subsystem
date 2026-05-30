package com.flexikanban.userservice.controller;

import com.flexikanban.userservice.model.AppUser;
import com.flexikanban.userservice.model.Roles;
import com.flexikanban.userservice.model.TrustedClient;
import com.flexikanban.userservice.model.Who;
import com.flexikanban.userservice.repository.UserRepository;
import com.flexikanban.userservice.repository.WhoRepository;
import com.flexikanban.userservice.security.jwt.JwtTokenProviderRS;
import com.flexikanban.userservice.service.RefreshTokenService;
import com.flexikanban.userservice.service.TrustedClientService;
import com.flexikanban.userservice.service.UserService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.ResponseEntity;
import org.springframework.test.util.ReflectionTestUtils;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InternalControllerTest {
    private static final Instant TEST_NOW = Instant.parse("2036-03-19T10:00:00Z");
    private static final String ADMIN_PANEL_SIGNING_SECRET = "test-admin-panel-signing-secret";

    @Mock
    private WhoRepository whoRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private UserService userService;
    @Mock
    private TrustedClientService trustedClientService;
    @Mock
    private JwtTokenProviderRS jwtTokenProviderRS;
    @Mock
    private RefreshTokenService refreshTokenService;

    @Test
    void safeModeByUserIDReturnsValueForExistingUser() {
        InternalController controller = controller("internal-token");
        UUID userID = UUID.randomUUID();
        AppUser user = new AppUser();
        user.setId(userID);
        user.setSafeMode(true);
        when(userRepository.findById(userID)).thenReturn(Optional.of(user));

        ResponseEntity<?> response = controller.safeModeByUserID("internal-token", userID.toString());

        assertEquals(200, response.getStatusCode().value(), "input.userId=existing expected.status=200 actual.status=%d".formatted(response.getStatusCode().value()));
        @SuppressWarnings("unchecked")
        Map<String, Object> body = (Map<String, Object>) response.getBody();
        assertNotNull(body, "input.userId=existing expected.body!=null actual.body=null");
        assertEquals(Boolean.TRUE, body.get("safeMode"), "input.safeMode=true expected.response.safeMode=true actual.response.safeMode=%s".formatted(body.get("safeMode")));
    }

    @Test
    void safeModeByUserIDReturnsForbiddenForInvalidToken() {
        InternalController controller = controller("internal-token");

        ResponseEntity<?> response = controller.safeModeByUserID("bad-token", UUID.randomUUID().toString());

        assertEquals(403, response.getStatusCode().value(), "input.token=bad-token expected.status=403 actual.status=%d".formatted(response.getStatusCode().value()));
    }

    @Test
    void safeModeByUserIDReturnsBadRequestForInvalidUUID() {
        InternalController controller = controller("internal-token");

        ResponseEntity<?> response = controller.safeModeByUserID("internal-token", "bad-uuid");

        assertEquals(400, response.getStatusCode().value(), "input.userId=bad-uuid expected.status=400 actual.status=%d".formatted(response.getStatusCode().value()));
    }

    @Test
    void safeModeByUserIDReturnsNotFoundWhenUserMissing() {
        InternalController controller = controller("internal-token");
        UUID userID = UUID.randomUUID();
        when(userRepository.findById(userID)).thenReturn(Optional.empty());

        ResponseEntity<?> response = controller.safeModeByUserID("internal-token", userID.toString());

        assertEquals(404, response.getStatusCode().value(), "input.userId=missing expected.status=404 actual.status=%d".formatted(response.getStatusCode().value()));
    }

    @Test
    void createTrustedClientReturnsSecretForValidInternalToken() {
        InternalController controller = controller("internal-token");
        TrustedClient client = new TrustedClient();
        client.setClientId("svc_demo");
        client.setDisplayName("Demo");
        client.setCreatedAt(Instant.parse("2026-03-12T10:00:00Z"));
        client.setUpdatedAt(Instant.parse("2026-03-12T10:05:00Z"));
        client.setLastRotatedAt(Instant.parse("2026-03-12T10:00:00Z"));
        when(trustedClientService.createClient(null))
                .thenReturn(new TrustedClientService.IssuedTrustedClientSecret(client, "sso_secret"));

        ResponseEntity<?> response = controller.createTrustedClient("internal-token", adminHeaders(), null);

        assertEquals(200, response.getStatusCode().value(), "input.token=internal-token expected.status=200 actual.status=%d".formatted(response.getStatusCode().value()));
        @SuppressWarnings("unchecked")
        Map<String, Object> body = (Map<String, Object>) response.getBody();
        assertNotNull(body, "input.token=internal-token expected.body!=null actual.body=null");
        assertEquals("svc_demo", body.get("clientId"),
                "expected.clientId=svc_demo actual.clientId=%s".formatted(body.get("clientId")));
        assertEquals("sso_secret", body.get("clientSecret"),
                "expected.clientSecret=sso_secret actual.clientSecret=%s".formatted(body.get("clientSecret")));
        assertEquals("2026-03-12T10:00:00Z", body.get("createdAt"),
                "expected.createdAt=2026-03-12T10:00:00Z actual.createdAt=%s".formatted(body.get("createdAt")));
        assertEquals("2026-03-12T10:05:00Z", body.get("updatedAt"),
                "expected.updatedAt=2026-03-12T10:05:00Z actual.updatedAt=%s".formatted(body.get("updatedAt")));
    }

    @Test
    void createTrustedClientReturnsJsonStorageError() {
        InternalController controller = controller("internal-token");
        when(trustedClientService.createClient(null))
                .thenThrow(new DataIntegrityViolationException("boom"));

        ResponseEntity<?> response = controller.createTrustedClient("internal-token", adminHeaders(), null);

        assertEquals(500, response.getStatusCode().value(), "expected.status=500 actual.status=%d".formatted(response.getStatusCode().value()));
        @SuppressWarnings("unchecked")
        Map<String, Object> body = (Map<String, Object>) response.getBody();
        assertNotNull(body, "expected.body!=null actual.body=null");
        assertTrue(String.valueOf(body.get("error")).contains("SSO client storage error"),
                "expected storage error message actual.error=%s".formatted(body.get("error")));
    }

    @Test
    void grantAdminRoleRequiresSeparateAdminRoleToken() {
        InternalController controller = controller("internal-token");
        ReflectionTestUtils.setField(controller, "internalAdminRoleToken", "");

        ResponseEntity<?> response = controller.grantAdminRole(
                "internal-token",
                "admin-role-token",
                adminHeaders(),
                Map.of("email", "admin@example.com")
        );

        assertEquals(503, response.getStatusCode().value(),
                "expected.status=503 actual.status=%d".formatted(response.getStatusCode().value()));
        @SuppressWarnings("unchecked")
        Map<String, Object> body = (Map<String, Object>) response.getBody();
        assertNotNull(body, "expected.body!=null actual.body=null");
        assertEquals("Internal admin role token is not configured", body.get("error"),
                "expected.error=Internal admin role token is not configured actual.error=%s"
                        .formatted(body.get("error")));
    }

    @Test
    void grantAdminRoleRejectsInvalidSeparateAdminRoleToken() {
        InternalController controller = controller("internal-token");

        ResponseEntity<?> response = controller.grantAdminRole(
                "internal-token",
                "bad-admin-role-token",
                adminHeaders(),
                Map.of("email", "admin@example.com")
        );

        assertEquals(403, response.getStatusCode().value(),
                "expected.status=403 actual.status=%d".formatted(response.getStatusCode().value()));
    }

    @Test
    void grantAdminRoleUsesSeparateAdminRoleTokenForSuccessfulCall() {
        InternalController controller = controller("internal-token");
        when(userService.grantAdminRoleByEmail("admin@example.com"))
                .thenReturn(Map.of("message", "Роль ADMIN выдана", "granted", true));

        ResponseEntity<?> response = controller.grantAdminRole(
                "internal-token",
                "admin-role-token",
                adminHeaders(),
                Map.of("email", "admin@example.com")
        );

        assertEquals(200, response.getStatusCode().value(),
                "expected.status=200 actual.status=%d".formatted(response.getStatusCode().value()));
        @SuppressWarnings("unchecked")
        Map<String, Object> body = (Map<String, Object>) response.getBody();
        assertNotNull(body, "expected.body!=null actual.body=null");
        assertEquals(Boolean.TRUE, body.get("granted"),
                "expected.granted=true actual.granted=%s".formatted(body.get("granted")));
    }

    @Test
    void userContextReturnsEmailAndSafeMode() {
        InternalController controller = controller("internal-token");
        UUID userID = UUID.randomUUID();
        AppUser user = buildUser(userID, "user@example.com", true);
        when(userRepository.findById(userID)).thenReturn(Optional.of(user));

        ResponseEntity<?> response = controller.userContext("internal-token", adminHeaders(), userID.toString());

        assertEquals(200, response.getStatusCode().value(), "expected.status=200 actual.status=%d".formatted(response.getStatusCode().value()));
        @SuppressWarnings("unchecked")
        Map<String, Object> body = (Map<String, Object>) response.getBody();
        assertNotNull(body, "expected.body!=null actual.body=null");
        assertEquals("user@example.com", body.get("email"),
                "expected.email=user@example.com actual.email=%s".formatted(body.get("email")));
        assertEquals(Boolean.TRUE, body.get("safe_mode"),
                "expected.safe_mode=true actual.safe_mode=%s".formatted(body.get("safe_mode")));
    }

    @Test
    void userContextRequiresAdminPanelAttestation() {
        InternalController controller = controller("internal-token");

        ResponseEntity<?> response = controller.userContext("internal-token", Map.of(), UUID.randomUUID().toString());

        assertEquals(403, response.getStatusCode().value(),
                "expected.status=403 actual.status=%d".formatted(response.getStatusCode().value()));
    }

    @Test
    void accessSessionActiveReturnsCurrentState() {
        InternalController controller = controller("internal-token");
        UUID userID = UUID.randomUUID();
        UUID sessionID = UUID.randomUUID();
        AppUser user = buildUser(userID, "user@example.com", false);
        when(userRepository.findById(userID)).thenReturn(Optional.of(user));
        when(refreshTokenService.isAccessSessionActive("user@example.com", sessionID)).thenReturn(true);

        ResponseEntity<?> response = controller.accessSessionActive("internal-token", userID.toString(), sessionID.toString());

        assertEquals(200, response.getStatusCode().value(),
                "expected.status=200 actual.status=%d".formatted(response.getStatusCode().value()));
        @SuppressWarnings("unchecked")
        Map<String, Object> body = (Map<String, Object>) response.getBody();
        assertNotNull(body, "expected.body!=null actual.body=null");
        assertEquals(Boolean.TRUE, body.get("active"),
                "expected.active=true actual.active=%s".formatted(body.get("active")));
    }

    @Test
    void accessSessionActiveRejectsBadSessionId() {
        InternalController controller = controller("internal-token");
        UUID userID = UUID.randomUUID();

        ResponseEntity<?> response = controller.accessSessionActive("internal-token", userID.toString(), "bad-session");

        assertEquals(400, response.getStatusCode().value(),
                "expected.status=400 actual.status=%d".formatted(response.getStatusCode().value()));
    }

    @Test
    void createImpersonationTokenReturnsTemporaryAccessToken() {
        InternalController controller = controller("internal-token");
        UUID userID = UUID.randomUUID();
        AppUser user = buildUser(userID, "user@example.com", false);
        when(userRepository.findById(userID)).thenReturn(Optional.of(user));
        when(jwtTokenProviderRS.createAccessToken(
                org.mockito.ArgumentMatchers.eq("user@example.com"),
                org.mockito.ArgumentMatchers.anyMap(),
                org.mockito.ArgumentMatchers.any(Instant.class)
        )).thenReturn("impersonation-token");

        com.flexikanban.userservice.dto.ImpersonationTokenRequest request =
                new com.flexikanban.userservice.dto.ImpersonationTokenRequest();
        request.setUserId(userID.toString());
        // requestedBy теперь валидируется как короткий технический идентификатор, а не email.
        request.setRequestedBy("admin.console");
        request.setExpiresAt("2036-03-19T11:00:00Z");
        request.setDeleteAccessExpiresAt("2036-03-19T10:30:00Z");

        ResponseEntity<?> response = controller.createImpersonationToken("internal-token", adminHeaders(), request);

        assertEquals(200, response.getStatusCode().value(), "expected.status=200 actual.status=%d".formatted(response.getStatusCode().value()));
        @SuppressWarnings("unchecked")
        Map<String, Object> body = (Map<String, Object>) response.getBody();
        assertNotNull(body, "expected.body!=null actual.body=null");
        assertEquals("impersonation-token", body.get("accessToken"),
                "expected.accessToken=impersonation-token actual.accessToken=%s".formatted(body.get("accessToken")));
        assertEquals(Boolean.TRUE, body.get("deleteAccess"),
                "expected.deleteAccess=true actual.deleteAccess=%s".formatted(body.get("deleteAccess")));
    }

    @Test
    void createImpersonationTokenRejectsPrivilegedTargetByDefault() {
        InternalController controller = controller("internal-token");
        UUID userID = UUID.randomUUID();
        AppUser user = buildUser(userID, "admin@example.com", false, List.of("ADMIN"));
        when(userRepository.findById(userID)).thenReturn(Optional.of(user));

        com.flexikanban.userservice.dto.ImpersonationTokenRequest request =
                new com.flexikanban.userservice.dto.ImpersonationTokenRequest();
        request.setUserId(userID.toString());
        request.setRequestedBy("admin.console");
        request.setExpiresAt("2036-03-19T11:00:00Z");

        ResponseEntity<?> response = controller.createImpersonationToken("internal-token", adminHeaders(), request);

        assertEquals(403, response.getStatusCode().value(),
                "expected.status=403 actual.status=%d".formatted(response.getStatusCode().value()));
        @SuppressWarnings("unchecked")
        Map<String, Object> body = (Map<String, Object>) response.getBody();
        assertNotNull(body, "expected.body!=null actual.body=null");
        assertEquals("Impersonation for privileged users is disabled by policy", body.get("error"),
                "expected.error=Impersonation for privileged users is disabled by policy actual.error=%s"
                        .formatted(body.get("error")));
    }

    @Test
    void createImpersonationTokenAllowsPrivilegedTargetWhenPolicyExplicitlyEnabled() {
        InternalController controller = controller("internal-token");
        ReflectionTestUtils.setField(controller, "allowPrivilegedImpersonationTargets", true);

        UUID userID = UUID.randomUUID();
        AppUser user = buildUser(userID, "admin@example.com", false, List.of("ADMIN"));
        when(userRepository.findById(userID)).thenReturn(Optional.of(user));
        when(jwtTokenProviderRS.createAccessToken(
                org.mockito.ArgumentMatchers.eq("admin@example.com"),
                org.mockito.ArgumentMatchers.anyMap(),
                org.mockito.ArgumentMatchers.any(Instant.class)
        )).thenReturn("privileged-impersonation-token");

        com.flexikanban.userservice.dto.ImpersonationTokenRequest request =
                new com.flexikanban.userservice.dto.ImpersonationTokenRequest();
        request.setUserId(userID.toString());
        request.setRequestedBy("admin.console");
        request.setExpiresAt("2036-03-19T11:00:00Z");

        ResponseEntity<?> response = controller.createImpersonationToken("internal-token", adminHeaders(), request);

        assertEquals(200, response.getStatusCode().value(),
                "expected.status=200 actual.status=%d".formatted(response.getStatusCode().value()));
        @SuppressWarnings("unchecked")
        Map<String, Object> body = (Map<String, Object>) response.getBody();
        assertNotNull(body, "expected.body!=null actual.body=null");
        assertEquals("privileged-impersonation-token", body.get("accessToken"),
                "expected.accessToken=privileged-impersonation-token actual.accessToken=%s"
                        .formatted(body.get("accessToken")));
    }

    private InternalController controller(String internalToken) {
        // Фиксируем часы теста, чтобы TTL impersonation проверялся детерминированно.
        Clock fixedClock = Clock.fixed(TEST_NOW, ZoneOffset.UTC);
        InternalController controller = new InternalController(
                whoRepository,
                userRepository,
                userService,
                trustedClientService,
                refreshTokenService,
                jwtTokenProviderRS,
                fixedClock
        );
        ReflectionTestUtils.setField(controller, "internalApiToken", internalToken);
        ReflectionTestUtils.setField(controller, "internalAdminRoleToken", "admin-role-token");
        ReflectionTestUtils.setField(controller, "adminPanelSigningSecret", ADMIN_PANEL_SIGNING_SECRET);
        ReflectionTestUtils.setField(controller, "impersonationMaxTtlSeconds", 3600L);
        ReflectionTestUtils.setField(controller, "requestedByMaxLength", 128);
        ReflectionTestUtils.setField(controller, "allowPrivilegedImpersonationTargets", false);
        ReflectionTestUtils.setField(controller, "privilegedImpersonationRoles", "ADMIN");
        return controller;
    }

    private Map<String, String> adminHeaders() {
        String timestamp = String.valueOf(TEST_NOW.getEpochSecond());
        String email = "admin@example.com";
        String role = "admin";
        String payload = String.join("\n", "admin-panel", email, role, timestamp);
        return Map.of(
                "X-Admin-Panel", "admin-panel",
                "X-Admin-Panel-Email", email,
                "X-Admin-Panel-Role", role,
                "X-Admin-Panel-Timestamp", timestamp,
                "X-Admin-Panel-Signature", signAdminPayload(payload)
        );
    }

    private String signAdminPayload(String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(ADMIN_PANEL_SIGNING_SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] digest = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
            StringBuilder out = new StringBuilder(digest.length * 2);
            for (byte item : digest) {
                out.append(String.format("%02x", item & 0xff));
            }
            return out.toString();
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private AppUser buildUser(UUID userID, String email, boolean safeMode) {
        return buildUser(userID, email, safeMode, List.of());
    }

    private AppUser buildUser(UUID userID, String email, boolean safeMode, List<String> roles) {
        AppUser user = new AppUser();
        user.setId(userID);
        user.setSafeMode(safeMode);
        user.setEnable(true);
        user.setLocked(false);
        user.setName("Demo User");
        Who who = new Who();
        who.setId(userID);
        who.setEmail(email);
        who.setAppUser(user);
        user.setWho(who);

        if (roles != null && !roles.isEmpty()) {
            Roles rolesEntity = new Roles();
            rolesEntity.setId(userID);
            rolesEntity.setAppUser(user);
            rolesEntity.setAppUserRole(Map.of("roles", roles));
            user.setRoles(rolesEntity);
        }

        return user;
    }
}
