package com.circleup.auth.security;

/**
 * Contract for tracking failed login attempts and enforcing brute-force cooldowns.
 */
public interface LoginAttemptTracker {

	void assertNotBlocked(String clientIp, String normalizedEmail);

	void recordFailure(String clientIp, String normalizedEmail);

	void recordSuccess(String clientIp, String normalizedEmail);
}
