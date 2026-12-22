package com.circleup.user_service.security;

/**
 * Thrown when token revocation / version lookup cannot be performed (for
 * example, Redis is unreachable or the Redis contract has not been configured).
 *
 * Security behavior is fail-closed: tokens must NOT be accepted when this
 * exception occurs.
 */
public class TokenVersionCheckUnavailableException extends RuntimeException {

    public TokenVersionCheckUnavailableException(String message) {
        super(message);
    }

    public TokenVersionCheckUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
