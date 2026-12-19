package com.circleup.auth.exception;

/**
 * Thrown when a refresh token is missing, invalid, expired, revoked, or reused.
 */
public class InvalidRefreshTokenException extends RuntimeException {

	public static final String ERROR_CODE = "INVALID_REFRESH_TOKEN";

	public InvalidRefreshTokenException(String message) {
		super(message);
	}
}
