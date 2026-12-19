package com.circleup.auth.exception;

/**
 * Thrown when an email verification token is missing, invalid, expired, or already consumed.
 */
public class InvalidVerificationTokenException extends RuntimeException {

	public static final String ERROR_CODE = "INVALID_VERIFICATION_TOKEN";

	public InvalidVerificationTokenException(String message) {
		super(message);
	}
}
