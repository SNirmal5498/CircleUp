package com.circleup.user_service.exception;

/**
 * Thrown when a profile is created with an email that already exists.
 * Translated to HTTP 409 by GlobalExceptionHandler.
 *
 * Note: the agreed schema has no UNIQUE constraint on users.email, so this
 * check is an application-level safeguard. If the shared design later adds
 * a database constraint, this check remains harmless and can stay.
 */
public class EmailAlreadyInUseException extends RuntimeException {

    public EmailAlreadyInUseException(String email) {
        super("Email is already in use by another profile");
    }
}
