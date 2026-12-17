package com.circleup.auth.exception;

/**
 * Thrown when valid credentials belong to a disabled user account.
 */
public class AccountDisabledException extends RuntimeException {

	public AccountDisabledException(String message) {
		super(message);
	}
}
