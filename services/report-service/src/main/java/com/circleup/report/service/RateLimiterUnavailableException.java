package com.circleup.report.service;

/**
 * Thrown when the distributed Valkey rate limiter is unavailable (fail-closed -> HTTP 503).
 */
public class RateLimiterUnavailableException extends RuntimeException {
	public RateLimiterUnavailableException(String message) {
		super(message);
	}
}
