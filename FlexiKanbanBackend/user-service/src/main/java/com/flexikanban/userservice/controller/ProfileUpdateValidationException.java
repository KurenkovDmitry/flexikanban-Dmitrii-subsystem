package com.flexikanban.userservice.controller;

/**
 * Исключение для ошибок прикладной валидации profile update.
 */
public class ProfileUpdateValidationException extends RuntimeException {

    public ProfileUpdateValidationException(String message, Throwable cause) {
        super(message, cause);
    }
}
