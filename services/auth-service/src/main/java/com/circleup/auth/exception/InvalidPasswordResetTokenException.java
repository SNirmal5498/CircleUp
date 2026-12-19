package com.circleup.auth.exception;

/**
 * Thrown when a password reset token is missing, invalid, expired, or already consumed.
 */
public class InvalidPasswordResetTokenException extends RuntimeException {

	public static final String ERROR_CODE = "INVALID_RESET_TOKEN";

	public InvalidPasswordResetTokenException(String message) {
		super(message);
	}
}
