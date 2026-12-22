package com.circleup.user_service.exception;

/**
 * Thrown when an authenticated user tries to create a profile that already
 * exists for their Auth Service subject ({@code sub}).
 * Translated to HTTP 409 by GlobalExceptionHandler.
 */
public class UserAlreadyExistsException extends RuntimeException {

    public UserAlreadyExistsException(String userId) {
        super("User profile already exists for id: " + userId);
    }
}
