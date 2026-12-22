package com.circleup.group_service.exception;

/**
 * Raised when User Service cannot be reached to verify an invitee's existence.
 */
public class UserServiceUnavailableException extends RuntimeException {

    public UserServiceUnavailableException(String message) {
        super(message);
    }

    public UserServiceUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
