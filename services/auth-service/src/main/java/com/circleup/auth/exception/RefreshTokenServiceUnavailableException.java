package com.circleup.auth.exception;

/**
 * Thrown when Redis-backed session persistence is unavailable under fail-closed policy.
 */
public class RefreshTokenServiceUnavailableException extends RuntimeException {

	public static final String ERROR_CODE = "SESSION_SERVICE_UNAVAILABLE";
	private static final long DEFAULT_RETRY_AFTER_SECONDS = 5L;

	private final long retryAfterSeconds;

	public RefreshTokenServiceUnavailableException(String message) {
		this(message, DEFAULT_RETRY_AFTER_SECONDS);
	}

	public RefreshTokenServiceUnavailableException(String message, long retryAfterSeconds) {
		super(message);
		this.retryAfterSeconds = Math.max(1L, retryAfterSeconds);
	}

	public long getRetryAfterSeconds() {
		return retryAfterSeconds;
	}
}
