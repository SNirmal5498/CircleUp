package com.circleup.auth.exception;

/**
 * Raised when a requested user account does not exist.
 */
public class UserNotFoundException extends RuntimeException {

	public static final String ERROR_CODE = "USER_NOT_FOUND";

	public UserNotFoundException(String message) {
		super(message);
	}
}
