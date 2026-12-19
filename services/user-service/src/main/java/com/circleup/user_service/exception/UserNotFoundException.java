package com.circleup.user_service.exception;

/**
 * Thrown when a profile lookup targets an unknown userId.
 * Translated to HTTP 404 by GlobalExceptionHandler.
 */
public class UserNotFoundException extends RuntimeException {

    public UserNotFoundException(String userId) {
        super("User not found: " + userId);
    }
}
