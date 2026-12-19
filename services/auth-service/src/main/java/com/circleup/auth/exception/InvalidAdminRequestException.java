package com.circleup.auth.exception;

/**
 * Raised when an administrative query or mutation contains invalid parameters (e.g., invalid role or page size).
 */
public class InvalidAdminRequestException extends RuntimeException {

	public static final String ERROR_CODE = "VALIDATION_ERROR";

	public InvalidAdminRequestException(String message) {
		super(message);
	}
}
