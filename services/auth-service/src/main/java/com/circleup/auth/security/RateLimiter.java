package com.circleup.auth.security;

import java.time.Duration;

/**
 * Distributed or local endpoint rate-limiter contract.
 */
public interface RateLimiter {

	RateLimitDecision tryAcquire(String endpoint, String clientIp, int maxRequests, Duration window);

	record RateLimitDecision(boolean allowed, long retryAfterSeconds) {
		public static RateLimitDecision permitted() {
			return new RateLimitDecision(true, 0L);
		}

		public static RateLimitDecision rejected(long retryAfterSeconds) {
			return new RateLimitDecision(false, Math.max(1L, retryAfterSeconds));
		}
	}
}
