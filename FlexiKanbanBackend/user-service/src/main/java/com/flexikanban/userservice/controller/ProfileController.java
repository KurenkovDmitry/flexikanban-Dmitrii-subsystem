package com.flexikanban.userservice.controller;

import com.flexikanban.userservice.dto.UpdateUserRequest;
import com.flexikanban.userservice.dto.UpdateUserResponse;
import com.flexikanban.userservice.dto.UserProfileResponse;
import com.flexikanban.userservice.dto.UserSessionsResponse;
import com.flexikanban.userservice.model.AppUser;
import com.flexikanban.userservice.security.jwt.AccessTokenClaimsFactory;
import com.flexikanban.userservice.security.jwt.JwtAuthenticationFilterRS;
import com.flexikanban.userservice.security.jwt.JwtTokenProviderRS;
import com.flexikanban.userservice.service.ProfileService;
import com.flexikanban.userservice.web.CookieUtil;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.Locale;
import java.util.UUID;

/**
 * REST-контроллер для чтения и обновления профиля текущего пользователя.
 */
@RestController
@RequestMapping("/api/users/profile")
@RequiredArgsConstructor
public class ProfileController {

    private final ProfileService profileService;
    private final AccessTokenClaimsFactory accessTokenClaimsFactory;
    private final JwtTokenProviderRS jwtTokenProviderRS;
    private final CookieUtil cookieUtil;

    /**
     * Возвращает профиль текущего пользователя.
     */
    @GetMapping("/me")
    public ResponseEntity<UserProfileResponse> getCurrentUser() {
        return ResponseEntity.ok(profileService.getCurrentProfile());
    }

    /**
     * Возвращает активные сессии текущего пользователя.
     */
    @GetMapping("/sessions")
    public ResponseEntity<UserSessionsResponse> getCurrentSessions(HttpServletRequest request) {
        String currentRefreshToken = cookieUtil.getRefreshTokenFromCookie(request);
        return ResponseEntity.ok(profileService.getCurrentSessions(currentRefreshToken));
    }

    /**
     * Завершает конкретную session-запись текущего пользователя.
     */
    @DeleteMapping("/sessions/{sessionId}")
    public ResponseEntity<Void> terminateSession(@PathVariable UUID sessionId,
                                                 HttpServletRequest request,
                                                 HttpServletResponse response) {
        String currentRefreshToken = cookieUtil.getRefreshTokenFromCookie(request);
        boolean currentSessionTerminated;
        try {
            currentSessionTerminated = profileService.terminateCurrentUserSession(sessionId, currentRefreshToken);
        } catch (IllegalArgumentException ex) {
            throw new ProfileSessionNotFoundException(ex.getMessage(), ex);
        }

        // Если пользователь завершил именно текущую сессию этого браузера,
        // обязательно подчищаем локальную refresh cookie.
        if (currentSessionTerminated) {
            cookieUtil.clearRefreshTokenCookie(request, response);
        }

        return ResponseEntity.noContent().build();
    }

    /**
     * Удаляет текущий аватар пользователя.
     */
    @DeleteMapping("/avatar")
    public ResponseEntity<Void> deleteCurrentAvatar() {
        profileService.deleteCurrentUserAvatar();
        return ResponseEntity.noContent().build();
    }

    /**
     * Обновляет профиль пользователя без файла аватара.
     */
    @PutMapping(value = "/update", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<UpdateUserResponse> updateUser(@RequestBody(required = false) UpdateUserRequest request,
                                                         HttpServletRequest httpServletRequest) {
        return handleUpdate(request, null, httpServletRequest);
    }

    /**
     * Обновляет профиль пользователя вместе с аватаром.
     */
    @PutMapping(value = "/update", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<UpdateUserResponse> updateUserWithAvatar(
            @RequestPart(value = "user", required = false) UpdateUserRequest request,
            @RequestPart(value = "avatar", required = false) MultipartFile avatar,
            HttpServletRequest httpServletRequest
    ) {
        return handleUpdate(request, avatar, httpServletRequest);
    }

    /**
     * Общий метод обновления профиля для JSON и multipart сценариев.
     */
    private ResponseEntity<UpdateUserResponse> handleUpdate(UpdateUserRequest request,
                                                           MultipartFile avatar,
                                                           HttpServletRequest httpServletRequest) {
        // Если DTO не пришёл, подменяем его пустым объектом,
        // чтобы дальше безопасно обработать частичный update.
        UpdateUserRequest safeRequest = request != null ? request : new UpdateUserRequest();

        try {
            // Валидируем patch-поля до входа в сервис,
            // но сохраняем текущий единый DTO-формат ошибки для frontend.
            safeRequest.validateForPartialUpdate();
        } catch (IllegalArgumentException ex) {
            throw new ProfileUpdateValidationException(ex.getMessage(), ex);
        }

        AppUser updatedUser;
        try {
            // В сервисном слое обновляем профиль и при необходимости аватар.
            updatedUser = avatar != null
                    ? profileService.updateUser(safeRequest, avatar)
                    : profileService.updateUser(safeRequest);
        } catch (IllegalArgumentException ex) {
            throw new ProfileUpdateValidationException(ex.getMessage(), ex);
        } catch (RuntimeException ex) {
            throw new ProfileUpdateFailedException("Profile update failed while persisting profile changes", ex);
        }

        try {
            // После успешного изменения профиля перевыпускаем access token,
            // чтобы клиент сразу получил актуальные claims пользователя.
            String newAccessToken = issueUpdatedAccessToken(
                    updatedUser,
                    resolveCurrentAccessSessionId(httpServletRequest)
            );
            return ResponseEntity.ok(UpdateUserResponse.success(newAccessToken));
        } catch (RuntimeException ex) {
            throw new ProfileUpdateFailedException("Profile update succeeded but access token reissue failed", ex);
        }
    }

    /**
     * Выпускает новый access token на основе уже обновлённого пользователя.
     */
    private String issueUpdatedAccessToken(AppUser user, UUID sessionId) {
        if (user == null || user.getId() == null) {
            throw new IllegalStateException("Пользователь не найден");
        }

        // Для перевыпуска токена берём email прямо из доменной модели пользователя,
        // а не читаем его заново из SecurityContext в контроллер-слое.
        String email = resolveEmail(user);

        return jwtTokenProviderRS.createAccessToken(
                email,
                accessTokenClaimsFactory.buildClaims(
                        user.getId(),
                        user.isSafeMode(),
                        accessTokenClaimsFactory.extractRoles(user),
                        sessionId
                )
        );
    }

    /**
     * Возвращает session_id уже проверенного access token из request-атрибута фильтра.
     */
    private UUID resolveCurrentAccessSessionId(HttpServletRequest request) {
        if (request == null) {
            return null;
        }

        Object rawSessionId = request.getAttribute(JwtAuthenticationFilterRS.ACCESS_SESSION_ID_REQUEST_ATTRIBUTE);
        if (rawSessionId instanceof UUID sessionId) {
            return sessionId;
        }
        return null;
    }

    /**
     * Возвращает email пользователя из доменной модели.
     */
    private String resolveEmail(AppUser user) {
        if (user.getWho() == null || user.getWho().getEmail() == null) {
            throw new IllegalStateException("Не удалось определить email пользователя");
        }

        String email = user.getWho().getEmail().trim().toLowerCase(Locale.ROOT);
        if (email.isBlank()) {
            throw new IllegalStateException("Не удалось определить email пользователя");
        }
        return email;
    }
}
