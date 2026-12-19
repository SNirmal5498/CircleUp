package com.circleup.auth.exception;

/**
 * Thrown when a cookie-authenticated request originates from a disallowed Origin/Referer.
 */
public class ForbiddenOriginException extends RuntimeException {

	public static final String ERROR_CODE = "FORBIDDEN_ORIGIN";

	public ForbiddenOriginException(String message) {
		super(message);
	}
}
