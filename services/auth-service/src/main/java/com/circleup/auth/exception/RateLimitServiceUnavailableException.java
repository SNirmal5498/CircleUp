package com.circleup.auth.exception;

/**
 * Thrown when the distributed Redis rate-limiter backend is unavailable under fail-closed policy.
 */
public class RateLimitServiceUnavailableException extends RuntimeException {

	public static final String ERROR_CODE = "RATE_LIMITER_UNAVAILABLE";
	private static final long DEFAULT_RETRY_AFTER_SECONDS = 30L;

	private final long retryAfterSeconds;

	public RateLimitServiceUnavailableException(String message) {
		this(message, DEFAULT_RETRY_AFTER_SECONDS);
	}

	public RateLimitServiceUnavailableException(String message, long retryAfterSeconds) {
		super(message);
		this.retryAfterSeconds = Math.max(1L, retryAfterSeconds);
	}

	public long getRetryAfterSeconds() {
		return retryAfterSeconds;
	}
}
