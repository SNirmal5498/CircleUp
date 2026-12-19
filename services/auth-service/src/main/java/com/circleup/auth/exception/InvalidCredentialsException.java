package com.circleup.auth.exception;

/**
 * Thrown when login credentials do not match an existing account.
 */
public class InvalidCredentialsException extends RuntimeException {

	public InvalidCredentialsException(String message) {
		super(message);
	}
}
