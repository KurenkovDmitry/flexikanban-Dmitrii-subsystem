package com.flexikanban.userservice.controller;

/**
 * Исключение для сценария, когда запрошенная profile session недоступна текущему пользователю.
 */
public class ProfileSessionNotFoundException extends RuntimeException {

    public ProfileSessionNotFoundException(String message, Throwable cause) {
        super(message, cause);
    }
}
