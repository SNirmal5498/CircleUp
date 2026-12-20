package com.circleup.auth.security;

import java.time.Duration;
import java.util.UUID;

/**
 * Abstraction for opaque rotating refresh-token storage, reuse detection, and family revocation.
 */
public interface RefreshTokenStore {

	IssuedRefreshToken issue(UUID userId);

	RotationResult rotate(String rawToken);

	void revokeByRawToken(String rawToken);

	void revokeFamily(String familyId);

	void revokeAllForUser(UUID userId);

	record IssuedRefreshToken(String rawToken, String familyId, Duration maxAge) {
	}

	record RotationResult(UUID userId, String familyId, String nextRawToken, Duration remainingMaxAge) {
	}
}
