package com.flexikanban.userservice.service;

import com.flexikanban.userservice.dto.RegisterRequest;
import com.flexikanban.userservice.email.EmailServiceClient;
import com.flexikanban.userservice.model.AppUser;
import com.flexikanban.userservice.model.ConfirmationToken;
import com.flexikanban.userservice.model.DataSecret;
import com.flexikanban.userservice.model.Roles;
import com.flexikanban.userservice.model.Who;
import com.flexikanban.userservice.outbox.OutboxAggregateType;
import com.flexikanban.userservice.outbox.OutboxEventType;
import com.flexikanban.userservice.outbox.OutboxService;
import com.flexikanban.userservice.repository.AppUserRepository;
import com.flexikanban.userservice.repository.ConfirmationTokenRepository;
import com.flexikanban.userservice.repository.DataSecretRepository;
import com.flexikanban.userservice.repository.RolesRepository;
import com.flexikanban.userservice.repository.WhoRepository;
import com.flexikanban.userservice.security.EmailNotConfirmedException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock
    private AppUserRepository appUserRepository;
    @Mock
    private DataSecretRepository dataSecretRepository;
    @Mock
    private WhoRepository whoRepository;
    @Mock
    private RolesRepository rolesRepository;
    @Mock
    private ConfirmationTokenRepository confirmationTokenRepository;
    @Mock
    private EmailServiceClient emailServiceClient;
    @Mock
    private PasswordService passwordService;
    @Mock
    private OutboxService outboxService;

    private UserService userService;

    @BeforeEach
    void setUp() {
        userService = new UserService(
                appUserRepository,
                dataSecretRepository,
                whoRepository,
                rolesRepository,
                confirmationTokenRepository,
                emailServiceClient,
                passwordService,
                outboxService,
                "https://auth.flexikanban.local"
        );
    }

    @Test
    void grantAdminRoleRejectsInvalidEmail() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> userService.grantAdminRoleByEmail("invalid-email"));
        assertEquals("Неверный email", ex.getMessage(), "input.email=invalid-email expected.message='Неверный email' actual.message='%s'".formatted(ex.getMessage()));
    }

    @Test
    void grantAdminRoleThrowsWhenUserMissing() {
        when(whoRepository.findByEmail("admin@example.com")).thenReturn(Optional.empty());

        NoSuchElementException ex = assertThrows(NoSuchElementException.class, () -> userService.grantAdminRoleByEmail("admin@example.com"));
        assertEquals("Пользователь не найден", ex.getMessage(), "input.email=admin@example.com expected.message='Пользователь не найден' actual.message='%s'".formatted(ex.getMessage()));
    }

    @Test
    void grantAdminRoleAddsAdminWhenMissing() {
        Who who = buildWho("admin@example.com");
        Roles roles = new Roles();
        roles.setAppUserRole(new HashMap<>(Map.of("roles", List.of("user"))));
        who.getAppUser().setRoles(roles);
        when(whoRepository.findByEmail("admin@example.com")).thenReturn(Optional.of(who));
        when(rolesRepository.save(any(Roles.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Map<String, Object> response = userService.grantAdminRoleByEmail("admin@example.com");

        assertEquals(true, response.get("granted"), "input.roles=[user] expected.granted=true actual.granted=%s".formatted(response.get("granted")));
        assertEquals("Роль ADMIN выдана", response.get("message"), "input.roles=[user] expected.message='Роль ADMIN выдана' actual.message=%s".formatted(response.get("message")));
        assertEquals(List.of("USER", "ADMIN"), response.get("roles"), "input.roles=[user] expected.roles=[USER,ADMIN] actual.roles=%s".formatted(response.get("roles")));
        verify(rolesRepository).save(any(Roles.class));
    }

    @Test
    void grantAdminRoleReturnsFalseWhenAdminAlreadyExists() {
        Who who = buildWho("admin@example.com");
        Roles roles = new Roles();
        roles.setAppUserRole(new HashMap<>(Map.of("roles", List.of("ROLE_admin", "ADMIN", " admin "))));
        who.getAppUser().setRoles(roles);
        when(whoRepository.findByEmail("admin@example.com")).thenReturn(Optional.of(who));

        Map<String, Object> response = userService.grantAdminRoleByEmail("admin@example.com");

        assertEquals(false, response.get("granted"), "input.roles=[ROLE_admin,ADMIN, admin ] expected.granted=false actual.granted=%s".formatted(response.get("granted")));
        assertEquals(List.of("ADMIN"), response.get("roles"), "input.roles=[ROLE_admin,ADMIN, admin ] expected.roles=[ADMIN] actual.roles=%s".formatted(response.get("roles")));
    }

    @Test
    void revokeAdminRoleRemovesAdminWhenPresent() {
        Who who = buildWho("revoke@example.com");
        Roles roles = new Roles();
        roles.setAppUserRole(new HashMap<>(Map.of("roles", List.of("USER", "ADMIN"))));
        who.getAppUser().setRoles(roles);
        when(whoRepository.findByEmail("revoke@example.com")).thenReturn(Optional.of(who));

        Map<String, Object> response = userService.revokeAdminRoleByEmail("revoke@example.com");

        assertEquals(true, response.get("revoked"), "input.roles=[USER,ADMIN] expected.revoked=true actual.revoked=%s".formatted(response.get("revoked")));
        assertEquals(List.of("USER"), response.get("roles"), "input.roles=[USER,ADMIN] expected.roles=[USER] actual.roles=%s".formatted(response.get("roles")));
    }

    @Test
    void revokeAdminRoleKeepsUserFallbackWhenAdminWasOnlyRole() {
        Who who = buildWho("revoke@example.com");
        Roles roles = new Roles();
        roles.setAppUserRole(new HashMap<>(Map.of("roles", List.of("ADMIN"))));
        who.getAppUser().setRoles(roles);
        when(whoRepository.findByEmail("revoke@example.com")).thenReturn(Optional.of(who));

        Map<String, Object> response = userService.revokeAdminRoleByEmail("revoke@example.com");

        assertEquals(true, response.get("revoked"), "input.roles=[ADMIN] expected.revoked=true actual.revoked=%s".formatted(response.get("revoked")));
        assertEquals(List.of("USER"), response.get("roles"), "input.roles=[ADMIN] expected.roles=[USER] actual.roles=%s".formatted(response.get("roles")));
    }

    @Test
    void revokeAdminRoleReturnsFalseWhenAdminMissing() {
        Who who = buildWho("revoke@example.com");
        Roles roles = new Roles();
        roles.setAppUserRole(new HashMap<>(Map.of("roles", List.of("USER"))));
        who.getAppUser().setRoles(roles);
        when(whoRepository.findByEmail("revoke@example.com")).thenReturn(Optional.of(who));

        Map<String, Object> response = userService.revokeAdminRoleByEmail("revoke@example.com");

        assertEquals(false, response.get("revoked"), "input.roles=[USER] expected.revoked=false actual.revoked=%s".formatted(response.get("revoked")));
        assertEquals(List.of("USER"), response.get("roles"), "input.roles=[USER] expected.roles=[USER] actual.roles=%s".formatted(response.get("roles")));
    }

    @Test
    void listAdminsFiltersAndSortsUsers() {
        Who adminZ = buildWho("z-admin@example.com");
        adminZ.getAppUser().setRoles(withRoles("ADMIN"));

        Who userOnly = buildWho("user@example.com");
        userOnly.getAppUser().setRoles(withRoles("USER"));

        Who adminB = buildWho("b-admin@example.com");
        adminB.getAppUser().setRoles(withRoles("ROLE_admin"));

        Who noUser = new Who();
        noUser.setEmail("ghost@example.com");
        noUser.setAppUser(null);

        when(whoRepository.findAll()).thenReturn(List.of(adminZ, userOnly, adminB, noUser));

        Map<String, Object> response = userService.listAdmins();

        assertEquals(2, response.get("total"), "input.totalUsers=4 expected.adminTotal=2 actual.adminTotal=%s".formatted(response.get("total")));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> admins = (List<Map<String, Object>>) response.get("admins");
        assertEquals("b-admin@example.com", admins.get(0).get("email"), "input.emails=[z-admin,user,b-admin] expected.firstAdminEmail=b-admin@example.com actual.firstAdminEmail=%s".formatted(admins.get(0).get("email")));
        assertEquals("z-admin@example.com", admins.get(1).get("email"), "input.emails=[z-admin,user,b-admin] expected.secondAdminEmail=z-admin@example.com actual.secondAdminEmail=%s".formatted(admins.get(1).get("email")));
    }

    @Test
    void registerCreatesUserAndSendsEmail() {
        RegisterRequest request = registerRequest("Dima", "  DIMA@Example.com ", "ValidPass1");
        when(whoRepository.findByEmail("dima@example.com")).thenReturn(Optional.empty());
        when(appUserRepository.save(any(AppUser.class))).thenAnswer(invocation -> {
            AppUser saved = invocation.getArgument(0);
            saved.setId(UUID.randomUUID());
            return saved;
        });

        userService.register(request);

        ArgumentCaptor<AppUser> userCaptor = ArgumentCaptor.forClass(AppUser.class);
        verify(appUserRepository).save(userCaptor.capture());
        AppUser saved = userCaptor.getValue();
        assertEquals("Dima", saved.getName(), "input.name=Dima expected.savedName=Dima actual.savedName=%s".formatted(saved.getName()));
        assertTrue(saved.isLocked(), "input.newUser expected.locked=true actual.locked=false");
        assertFalse(saved.isEnable(), "input.newUser expected.enabled=false actual.enabled=true");
        assertEquals("dima@example.com", saved.getWho().getEmail(), "input.email=dima@example.com expected.savedEmail=dima@example.com actual.savedEmail=%s".formatted(saved.getWho().getEmail()));
        assertEquals(List.of("USER"), saved.getRoles().getAppUserRole().get("roles"), "input.defaultRole expected.roles=[USER] actual.roles=%s".formatted(saved.getRoles().getAppUserRole().get("roles")));
        assertNotNull(saved.getConfirmationToken(), "input.newUser expected.confirmationToken!=null actual.confirmationToken=null");

        verify(passwordService).setNewPassword(saved, "ValidPass1");
        verify(outboxService).saveEvent(eq(OutboxAggregateType.USER), eq(saved.getId().toString()), eq(OutboxEventType.CREATED), eq(saved), eq(null));
        ArgumentCaptor<String> emailBodyCaptor = ArgumentCaptor.forClass(String.class);
        verify(emailServiceClient).sendEmail(eq("dima@example.com"), eq("Подтверждение регистрации"), emailBodyCaptor.capture());
        String emailBody = emailBodyCaptor.getValue();
        assertTrue(emailBody.contains("Если кнопка не работает"), "input.emailBody expected.contains='Если кнопка не работает' actual.body=%s".formatted(emailBody));
        assertTrue(emailBody.contains("https://auth.flexikanban.local/api/users/confirm?token="), "input.emailBody expected.contains='https://auth.flexikanban.local/api/users/confirm?token=' actual.body=%s".formatted(emailBody));
    }

    @Test
    void registerRejectsAlreadyConfirmedExistingEmail() {
        AppUser existing = baseUser();
        ConfirmationToken token = new ConfirmationToken();
        token.setConfirmedAt(LocalDateTime.now());
        token.setAppUser(existing);
        existing.setConfirmationToken(token);
        Who existingWho = new Who();
        existingWho.setEmail("occupied@example.com");
        existingWho.setAppUser(existing);
        when(whoRepository.findByEmail("occupied@example.com")).thenReturn(Optional.of(existingWho));

        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> userService.register(registerRequest("User", "occupied@example.com", "ValidPass1")));
        assertEquals("Email занят", ex.getMessage(), "input.email=occupied@example.com expected.message='Email занят' actual.message='%s'".formatted(ex.getMessage()));
        verify(appUserRepository, never()).delete(existing);
        verify(appUserRepository, never()).save(any(AppUser.class));
    }

    @Test
    void registerDeletesUnconfirmedExistingUserAndCreatesNew() {
        AppUser existing = baseUser();
        ConfirmationToken token = new ConfirmationToken();
        token.setConfirmedAt(null);
        token.setAppUser(existing);
        existing.setConfirmationToken(token);
        Who existingWho = new Who();
        existingWho.setEmail("reused@example.com");
        existingWho.setAppUser(existing);
        when(whoRepository.findByEmail("reused@example.com")).thenReturn(Optional.of(existingWho));
        when(appUserRepository.save(any(AppUser.class))).thenAnswer(invocation -> {
            AppUser saved = invocation.getArgument(0);
            saved.setId(UUID.randomUUID());
            return saved;
        });

        userService.register(registerRequest("New User", "reused@example.com", "ValidPass1"));

        verify(appUserRepository).delete(existing);
        verify(appUserRepository).save(any(AppUser.class));
    }

    @Test
    void confirmTokenThrowsWhenMissing() {
        when(confirmationTokenRepository.findByToken("missing")).thenReturn(Optional.empty());

        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> userService.confirmToken("missing"));
        assertEquals("Токен не найден", ex.getMessage(), "input.token=missing expected.message='Токен не найден' actual.message='%s'".formatted(ex.getMessage()));
    }

    @Test
    void confirmTokenThrowsWhenAlreadyConfirmed() {
        ConfirmationToken token = confirmationTokenForUser(baseUser());
        token.setConfirmedAt(LocalDateTime.now().minusMinutes(1));
        when(confirmationTokenRepository.findByToken("already")).thenReturn(Optional.of(token));

        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> userService.confirmToken("already"));
        assertEquals("Токен уже подтверждён", ex.getMessage(), "input.token=already expected.message='Токен уже подтверждён' actual.message='%s'".formatted(ex.getMessage()));
    }

    @Test
    void confirmTokenLocksUserWhenExpired() {
        AppUser user = baseUser();
        user.setLocked(false);
        ConfirmationToken token = confirmationTokenForUser(user);
        token.setExpiresAt(LocalDateTime.now().minusMinutes(1));
        when(confirmationTokenRepository.findByToken("expired")).thenReturn(Optional.of(token));

        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> userService.confirmToken("expired"));
        assertEquals("Токен истёк, зарегистрируйтесь заново", ex.getMessage(), "input.token=expired expected.message='Токен истёк, зарегистрируйтесь заново' actual.message='%s'".formatted(ex.getMessage()));
        assertTrue(user.isLocked(), "input.token=expired expected.userLocked=true actual.userLocked=false");
        verify(appUserRepository).save(user);
        verify(confirmationTokenRepository, never()).save(any(ConfirmationToken.class));
    }

    @Test
    void confirmTokenActivatesUserWhenValid() {
        AppUser user = baseUser();
        user.setLocked(true);
        user.setEnable(false);
        ConfirmationToken token = confirmationTokenForUser(user);
        token.setExpiresAt(LocalDateTime.now().plusMinutes(10));
        token.setConfirmedAt(null);
        when(confirmationTokenRepository.findByToken("ok")).thenReturn(Optional.of(token));

        userService.confirmToken("ok");

        assertNotNull(token.getConfirmedAt(), "input.token=ok expected.confirmedAt!=null actual.confirmedAt=null");
        assertFalse(user.isLocked(), "input.token=ok expected.userLocked=false actual.userLocked=true");
        assertTrue(user.isEnable(), "input.token=ok expected.userEnabled=true actual.userEnabled=false");
        verify(confirmationTokenRepository).save(token);
        verify(appUserRepository).save(user);
        verify(outboxService).saveEvent(eq(OutboxAggregateType.USER), eq(user.getId().toString()), eq(OutboxEventType.UPDATED), eq(user), any(AppUser.class));
    }

    @Test
    void loadUserByUsernameThrowsWhenUserMissing() {
        when(whoRepository.findByEmail("missing@example.com")).thenReturn(Optional.empty());

        UsernameNotFoundException ex = assertThrows(UsernameNotFoundException.class, () -> userService.loadUserByUsername("missing@example.com"));
        assertEquals("Пользователь не найден", ex.getMessage(), "input.email=missing@example.com expected.message='Пользователь не найден' actual.message='%s'".formatted(ex.getMessage()));
    }

    @Test
    void loadUserByUsernameThrowsWhenEmailNotConfirmed() {
        AppUser user = baseUser();
        ConfirmationToken token = confirmationTokenForUser(user);
        token.setConfirmedAt(null);
        user.setConfirmationToken(token);
        Who who = new Who();
        who.setEmail("not-confirmed@example.com");
        who.setAppUser(user);
        when(whoRepository.findByEmail("not-confirmed@example.com")).thenReturn(Optional.of(who));

        EmailNotConfirmedException ex = assertThrows(EmailNotConfirmedException.class, () -> userService.loadUserByUsername("not-confirmed@example.com"));
        assertEquals("Email не подтверждён", ex.getMessage(), "input.email=not-confirmed@example.com expected.message='Email не подтверждён' actual.message='%s'".formatted(ex.getMessage()));
    }

    @Test
    void loadUserByUsernameThrowsWhenLockedOrDisabled() {
        AppUser user = baseUser();
        user.setLocked(true);
        user.setEnable(false);
        user.setConfirmationToken(null);
        Who who = new Who();
        who.setEmail("locked@example.com");
        who.setAppUser(user);
        when(whoRepository.findByEmail("locked@example.com")).thenReturn(Optional.of(who));

        UsernameNotFoundException ex = assertThrows(UsernameNotFoundException.class, () -> userService.loadUserByUsername("locked@example.com"));
        assertEquals("Пользователь заблокирован или не подтверждён", ex.getMessage(), "input.email=locked@example.com expected.message='Пользователь заблокирован или не подтверждён' actual.message='%s'".formatted(ex.getMessage()));
    }

    @Test
    void loadUserByUsernameReturnsUserDetailsWhenValid() {
        AppUser user = baseUser();
        user.setLocked(false);
        user.setEnable(true);
        user.setConfirmationToken(null);
        DataSecret secret = new DataSecret();
        secret.setPassword("encoded-secret");
        user.setDataSecret(secret);
        Who who = new Who();
        who.setEmail("valid@example.com");
        who.setAppUser(user);
        when(whoRepository.findByEmail("valid@example.com")).thenReturn(Optional.of(who));

        UserDetails details = userService.loadUserByUsername("valid@example.com");

        assertEquals("valid@example.com", details.getUsername(), "input.email=valid@example.com expected.username=valid@example.com actual.username=%s".formatted(details.getUsername()));
        assertEquals("encoded-secret", details.getPassword(), "input.email=valid@example.com expected.password=encoded-secret actual.password=%s".formatted(details.getPassword()));
        assertTrue(details.getAuthorities().stream().anyMatch(a -> "ROLE_USER".equals(a.getAuthority())),
                "input.email=valid@example.com expected.authoritiesContain=ROLE_USER actual.authorities=%s".formatted(details.getAuthorities()));
    }

    @Test
    void loadUserByUsernameNormalizesEmailBeforeLookup() {
        AppUser user = baseUser();
        user.setLocked(false);
        user.setEnable(true);
        user.setConfirmationToken(null);
        Who who = new Who();
        who.setEmail("valid@example.com");
        who.setAppUser(user);
        when(whoRepository.findByEmail("valid@example.com")).thenReturn(Optional.of(who));

        UserDetails details = userService.loadUserByUsername("  VALID@EXAMPLE.COM ");

        assertEquals("valid@example.com", details.getUsername(),
                "input.email='  VALID@EXAMPLE.COM ' expected.username=valid@example.com actual.username=%s".formatted(details.getUsername()));
    }

    @Test
    void forgotPasswordRejectsInvalidEmail() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> userService.forgotPassword("bad-email"));
        assertEquals("Неверный email", ex.getMessage(), "input.email=bad-email expected.message='Неверный email' actual.message='%s'".formatted(ex.getMessage()));
        verify(whoRepository, never()).findByEmail(any(String.class));
    }

    @Test
    void forgotPasswordThrowsWhenUserMissing() {
        when(whoRepository.findByEmail("missing@example.com")).thenReturn(Optional.empty());

        UsernameNotFoundException ex = assertThrows(UsernameNotFoundException.class, () -> userService.forgotPassword("missing@example.com"));
        assertEquals("Пользователь не найден", ex.getMessage(), "input.email=missing@example.com expected.message='Пользователь не найден' actual.message='%s'".formatted(ex.getMessage()));
    }

    @Test
    void forgotPasswordThrowsWhenUserLocked() {
        AppUser user = baseUser();
        user.setLocked(true);
        user.setEnable(true);
        Who who = new Who();
        who.setEmail("locked@example.com");
        who.setAppUser(user);
        when(whoRepository.findByEmail("locked@example.com")).thenReturn(Optional.of(who));

        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> userService.forgotPassword("locked@example.com"));
        assertEquals("Пользователь заблокирован", ex.getMessage(), "input.email=locked@example.com expected.message='Пользователь заблокирован' actual.message='%s'".formatted(ex.getMessage()));
    }

    @Test
    void forgotPasswordGeneratesTemporaryPasswordAndSendsEmail() {
        AppUser user = baseUser();
        user.setLocked(false);
        user.setEnable(true);
        Who who = new Who();
        who.setEmail("ok@example.com");
        who.setAppUser(user);
        when(whoRepository.findByEmail("ok@example.com")).thenReturn(Optional.of(who));
        when(passwordService.generateTemporaryPassword()).thenReturn("TempPass1A");

        userService.forgotPassword("ok@example.com");

        verify(passwordService).setTemporaryPassword(user, "TempPass1A");
        verify(dataSecretRepository).save(user.getDataSecret());
        verify(emailServiceClient).sendEmail(eq("ok@example.com"), eq("Восстановление пароля"), any(String.class));
    }

    private static RegisterRequest registerRequest(String name, String email, String password) {
        RegisterRequest request = new RegisterRequest();
        request.setName(name);
        request.setEmail(email);
        request.setPassword(password);
        return request;
    }

    private static Roles withRoles(String role) {
        Roles roles = new Roles();
        roles.setAppUserRole(new HashMap<>(Map.of("roles", List.of(role))));
        return roles;
    }

    private static Who buildWho(String email) {
        AppUser user = baseUser();
        Who who = new Who();
        who.setId(user.getId());
        who.setEmail(email);
        who.setAppUser(user);
        user.setWho(who);
        return who;
    }

    private static ConfirmationToken confirmationTokenForUser(AppUser user) {
        ConfirmationToken token = new ConfirmationToken();
        token.setToken(UUID.randomUUID().toString());
        token.setCreatedAt(LocalDateTime.now().minusMinutes(1));
        token.setExpiresAt(LocalDateTime.now().plusMinutes(10));
        token.setAppUser(user);
        user.setConfirmationToken(token);
        return token;
    }

    private static AppUser baseUser() {
        AppUser user = new AppUser();
        user.setId(UUID.randomUUID());
        user.setName("Test User");
        user.setLocked(false);
        user.setEnable(true);
        user.setSafeMode(false);
        user.setEndedGame(false);
        user.setMarketingNewsletterSubscribed(false);

        DataSecret secret = new DataSecret();
        secret.setAppUser(user);
        secret.setPassword("encoded");
        secret.setSalt("salt");
        user.setDataSecret(secret);

        Roles roles = new Roles();
        roles.setAppUser(user);
        roles.setAppUserRole(new HashMap<>(Map.of("roles", List.of("USER"))));
        user.setRoles(roles);

        return user;
    }
}
