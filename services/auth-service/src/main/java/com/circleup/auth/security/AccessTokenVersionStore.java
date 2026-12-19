package com.circleup.auth.security;

import java.util.UUID;

/**
 * Tracks authoritative per-user access-token versions for immediate JWT revocation.
 */
public interface AccessTokenVersionStore {

	/**
	 * Persists the latest token version (or disabled marker) in Redis so future requests validate
	 * without querying PostgreSQL.
	 */
	void syncUserVersion(UUID userId, long tokenVersion, boolean enabled);

	/**
	 * Validates the supplied JWT token version against Redis (falling back to DB only on cache miss).
	 * Implementations must fail closed if Redis is unavailable.
	 */
	ValidationStatus validateTokenVersion(UUID userId, long tokenVersion);

	enum ValidationStatus {
		VALID,
		REVOKED,
		UNAVAILABLE
	}
}
