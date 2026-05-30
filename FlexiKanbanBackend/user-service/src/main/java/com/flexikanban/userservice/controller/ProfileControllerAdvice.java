package com.flexikanban.userservice.controller;

import com.flexikanban.userservice.dto.UpdateUserResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MultipartException;

import java.util.Map;

/**
 * Глобальная нормализация ошибок для profile endpoint-ов.
 *
 * <p>Advice ограничен {@link ProfileController}, чтобы не менять контракты
 * остальных web-контуров user-service.</p>
 */
@Slf4j
@RestControllerAdvice(assignableTypes = ProfileController.class)
public class ProfileControllerAdvice {

    private static final String ERROR_RESPONSE_KEY = "error";
    private static final String CODE_RESPONSE_KEY = "code";
    private static final String SESSION_NOT_FOUND_CODE = "SESSION_NOT_FOUND";
    private static final String INVALID_PROFILE_UPDATE_REQUEST_MESSAGE =
            "Некорректный формат запроса на обновление профиля";

    /**
     * Возвращает прежний DTO-формат для ошибок валидации profile update.
     */
    @ExceptionHandler(ProfileUpdateValidationException.class)
    public ResponseEntity<UpdateUserResponse> handleProfileUpdateValidation(ProfileUpdateValidationException ex) {
        return ResponseEntity.badRequest().body(UpdateUserResponse.validationError(ex.getMessage()));
    }

    /**
     * Возвращает прежний DTO-формат для битого JSON/multipart на update endpoint-е.
     */
    @ExceptionHandler({HttpMessageNotReadableException.class, MultipartException.class})
    public ResponseEntity<UpdateUserResponse> handleMalformedProfileUpdateRequest(Exception ex) {
        return ResponseEntity.badRequest().body(UpdateUserResponse.validationError(
                INVALID_PROFILE_UPDATE_REQUEST_MESSAGE
        ));
    }

    /**
     * Сохраняет прежний 404-ответ при попытке завершить несуществующую session-запись.
     */
    @ExceptionHandler(ProfileSessionNotFoundException.class)
    public ResponseEntity<Map<String, Object>> handleProfileSessionNotFound(ProfileSessionNotFoundException ex) {
        return ResponseEntity.status(404).body(Map.of(
                ERROR_RESPONSE_KEY, ex.getMessage(),
                CODE_RESPONSE_KEY, SESSION_NOT_FOUND_CODE
        ));
    }

    /**
     * Нормализует внутренние ошибки update endpoint-а в стабильный DTO.
     */
    @ExceptionHandler(ProfileUpdateFailedException.class)
    public ResponseEntity<UpdateUserResponse> handleProfileUpdateFailure(ProfileUpdateFailedException ex) {
        log.error("{}", ex.getMessage(), ex);
        return ResponseEntity.internalServerError().body(UpdateUserResponse.internalError());
    }
}
