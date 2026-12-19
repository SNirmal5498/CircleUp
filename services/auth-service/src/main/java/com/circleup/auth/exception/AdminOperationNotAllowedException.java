package com.circleup.auth.exception;

/**
 * Raised when an administrative operation violates safety invariants such as
 * self-lockout, self-demotion, or removing the last active administrator.
 */
public class AdminOperationNotAllowedException extends RuntimeException {

	public static final String ERROR_CODE = "ADMIN_OPERATION_NOT_ALLOWED";

	public AdminOperationNotAllowedException(String message) {
		super(message);
	}
}
