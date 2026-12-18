package com.circleup.auth.exception;

/**
 * Thrown when an authentication endpoint rate limit or brute-force cooldown is exceeded.
 */
public class RateLimitExceededException extends RuntimeException {

	private final String errorCode;
	private final long retryAfterSeconds;

	public RateLimitExceededException(String errorCode, String message, long retryAfterSeconds) {
		super(message);
		this.errorCode = errorCode;
		this.retryAfterSeconds = Math.max(1L, retryAfterSeconds);
	}

	public String getErrorCode() {
		return errorCode;
	}

	public long getRetryAfterSeconds() {
		return retryAfterSeconds;
	}
}
