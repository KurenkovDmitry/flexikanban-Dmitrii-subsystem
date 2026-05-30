package com.flexikanban.userservice.controller;

import com.flexikanban.userservice.dto.UpdateUserRequest;
import com.flexikanban.userservice.dto.UserSessionsResponse;
import com.flexikanban.userservice.security.jwt.AccessTokenClaimsFactory;
import com.flexikanban.userservice.security.jwt.JwtAuthenticationFilterRS;
import com.flexikanban.userservice.security.jwt.JwtTokenProviderRS;
import com.flexikanban.userservice.service.ProfileService;
import com.flexikanban.userservice.web.CookieUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class ProfileControllerTest {

    private static final AccessTokenClaimsFactory ACCESS_TOKEN_CLAIMS_FACTORY = new AccessTokenClaimsFactory();

    @Mock
    private ProfileService profileService;

    @Mock
    private JwtTokenProviderRS jwtTokenProviderRS;

    @Mock
    private CookieUtil cookieUtil;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        ProfileController controller = new ProfileController(
                profileService,
                ACCESS_TOKEN_CLAIMS_FACTORY,
                jwtTokenProviderRS,
                cookieUtil
        );
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new ProfileControllerAdvice())
                .build();
    }

    @Test
    void getCurrentSessionsReturnsServicePayload() throws Exception {
        UserSessionsResponse expectedResponse = UserSessionsResponse.success(List.of(), 5);
        when(cookieUtil.getRefreshTokenFromCookie(any())).thenReturn("current-refresh-token");
        when(profileService.getCurrentSessions("current-refresh-token")).thenReturn(expectedResponse);

        mockMvc.perform(get("/api/users/profile/sessions"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.code").value("ACTIVE_SESSIONS_LOADED"))
                .andExpect(jsonPath("$.activeSessionCount").value(0))
                .andExpect(jsonPath("$.maxActiveSessions").value(5));
    }

    @Test
    void terminateSessionClearsCookieWhenCurrentSessionWasClosed() throws Exception {
        UUID sessionId = UUID.fromString("00000000-0000-0000-0000-000000000901");
        when(cookieUtil.getRefreshTokenFromCookie(any())).thenReturn("current-refresh-token");
        when(profileService.terminateCurrentUserSession(sessionId, "current-refresh-token")).thenReturn(true);

        mockMvc.perform(delete("/api/users/profile/sessions/{sessionId}", sessionId))
                .andExpect(status().isNoContent());

        verify(cookieUtil).clearRefreshTokenCookie(any(), any());
    }

    @Test
    void terminateSessionDoesNotClearCookieWhenAnotherSessionWasClosed() throws Exception {
        UUID sessionId = UUID.fromString("00000000-0000-0000-0000-000000000902");
        when(cookieUtil.getRefreshTokenFromCookie(any())).thenReturn("current-refresh-token");
        when(profileService.terminateCurrentUserSession(sessionId, "current-refresh-token")).thenReturn(false);

        mockMvc.perform(delete("/api/users/profile/sessions/{sessionId}", sessionId))
                .andExpect(status().isNoContent());

        verify(cookieUtil, never()).clearRefreshTokenCookie(any(), any());
    }

    @Test
    void terminateSessionReturnsNotFoundWhenServiceRejectsSessionId() throws Exception {
        UUID sessionId = UUID.fromString("00000000-0000-0000-0000-000000000903");
        when(cookieUtil.getRefreshTokenFromCookie(any())).thenReturn("current-refresh-token");
        when(profileService.terminateCurrentUserSession(sessionId, "current-refresh-token"))
                .thenThrow(new IllegalArgumentException("Сессия не найдена"));

        mockMvc.perform(delete("/api/users/profile/sessions/{sessionId}", sessionId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SESSION_NOT_FOUND"))
                .andExpect(jsonPath("$.error").value("Сессия не найдена"));
    }

    @Test
    void deleteCurrentAvatarDelegatesToService() throws Exception {
        mockMvc.perform(delete("/api/users/profile/avatar"))
                .andExpect(status().isNoContent());

        verify(profileService).deleteCurrentUserAvatar();
    }

    @Test
    void updateUserReturnsValidationDtoWhenRequestFailsPatchValidation() throws Exception {
        mockMvc.perform(put("/api/users/profile/update")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": " "
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("PROFILE_UPDATE_VALIDATION_FAILED"))
                .andExpect(jsonPath("$.message").value("Имя не может быть пустым"));

        verify(profileService, never()).updateUser(any(UpdateUserRequest.class));
    }

    @Test
    void updateUserReturnsValidationDtoWhenJsonIsMalformed() throws Exception {
        mockMvc.perform(put("/api/users/profile/update")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("PROFILE_UPDATE_VALIDATION_FAILED"))
                .andExpect(jsonPath("$.message").value("Некорректный формат запроса на обновление профиля"));
    }

    @Test
    void updateUserReturnsInternalErrorDtoWhenUnexpectedFailureOccurs() throws Exception {
        when(profileService.updateUser(any(UpdateUserRequest.class)))
                .thenThrow(new IllegalStateException("boom"));

        mockMvc.perform(put("/api/users/profile/update")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "safeMode": true
                                }
                                """))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("PROFILE_UPDATE_FAILED"))
                .andExpect(jsonPath("$.message").value("Ошибка при обновлении"));
    }

    @Test
    void updateUserReturnsInternalErrorDtoWhenAccessTokenReissueFails() throws Exception {
        UUID userId = UUID.fromString("00000000-0000-0000-0000-000000000905");
        when(profileService.updateUser(any(UpdateUserRequest.class))).thenReturn(TestUsers.userWithEmail(
                userId,
                "profile@example.com"
        ));
        when(jwtTokenProviderRS.createAccessToken(
                eq("profile@example.com"),
                eq(ACCESS_TOKEN_CLAIMS_FACTORY.buildClaims(userId, false, List.of()))
        ))
                .thenThrow(new IllegalStateException("jwt issue failed"));

        mockMvc.perform(put("/api/users/profile/update")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "safeMode": true
                                }
                                """))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("PROFILE_UPDATE_FAILED"))
                .andExpect(jsonPath("$.message").value("Ошибка при обновлении"));
    }

    @Test
    void updateUserAcceptsEmptyBodyAndReturnsSuccessPayload() throws Exception {
        UUID userId = UUID.fromString("00000000-0000-0000-0000-000000000904");
        when(profileService.updateUser(any(UpdateUserRequest.class))).thenReturn(TestUsers.userWithEmail(
                userId,
                "profile@example.com"
        ));
        when(jwtTokenProviderRS.createAccessToken(
                eq("profile@example.com"),
                eq(ACCESS_TOKEN_CLAIMS_FACTORY.buildClaims(userId, false, List.of()))
        ))
                .thenReturn("new-access-token");

        mockMvc.perform(put("/api/users/profile/update")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.code").value("PROFILE_UPDATED"))
                .andExpect(jsonPath("$.message").value("Профиль обновлен"))
                .andExpect(jsonPath("$.accessToken").value("new-access-token"));
    }

    @Test
    void updateUserPreservesCurrentSessionBindingWhenFilterProvidedSessionId() throws Exception {
        UUID userId = UUID.fromString("00000000-0000-0000-0000-000000000906");
        UUID sessionId = UUID.fromString("00000000-0000-0000-0000-000000000907");
        when(profileService.updateUser(any(UpdateUserRequest.class))).thenReturn(TestUsers.userWithEmail(
                userId,
                "profile@example.com"
        ));
        when(jwtTokenProviderRS.createAccessToken(
                eq("profile@example.com"),
                eq(ACCESS_TOKEN_CLAIMS_FACTORY.buildClaims(userId, false, List.of(), sessionId))
        ))
                .thenReturn("session-bound-access-token");

        mockMvc.perform(put("/api/users/profile/update")
                        .requestAttr(JwtAuthenticationFilterRS.ACCESS_SESSION_ID_REQUEST_ATTRIBUTE, sessionId)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value("session-bound-access-token"));
    }
}
