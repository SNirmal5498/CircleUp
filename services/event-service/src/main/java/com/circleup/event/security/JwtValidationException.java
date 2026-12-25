package com.circleup.event.security;

/**
 * Runtime exception raised when a JWT fails structural, signature, or claims validation.
 */
public class JwtValidationException extends RuntimeException {

    public enum Reason {
        MALFORMED_TOKEN,
        UNSUPPORTED_ALGORITHM,
        INVALID_SIGNATURE,
        TOKEN_EXPIRED,
        TOKEN_NOT_YET_VALID,
        INVALID_ISSUER,
        INVALID_TOKEN_TYPE,
        MISSING_EXPIRATION,
        MISSING_SUBJECT,
        INVALID_CLAIMS
    }

    private final Reason reason;

    public JwtValidationException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public JwtValidationException(Reason reason, String message, Throwable cause) {
        super(message, cause);
        this.reason = reason;
    }

    public Reason getReason() {
        return reason;
    }
}
