package com.circleup.auth.exception;

/**
 * Thrown when a password change violates policy (for example, reusing the current password).
 */
public class InvalidPasswordChangeException extends RuntimeException {

	public static final String ERROR_CODE = "SAME_AS_CURRENT_PASSWORD";

	public InvalidPasswordChangeException(String message) {
		super(message);
	}
}
