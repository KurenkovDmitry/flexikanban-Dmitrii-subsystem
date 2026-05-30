package com.flexikanban.userservice.controller;

/**
 * Исключение для нештатного сбоя profile update после прохождения прикладной валидации.
 */
public class ProfileUpdateFailedException extends RuntimeException {

    public ProfileUpdateFailedException(String message, Throwable cause) {
        super(message, cause);
    }
}
