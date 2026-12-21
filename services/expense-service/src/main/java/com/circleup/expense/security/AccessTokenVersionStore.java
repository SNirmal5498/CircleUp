package com.circleup.expense.security;

import java.util.UUID;

/**
 * Validates incoming JWT access token versions against the shared Redis revocation store.
 */
public interface AccessTokenVersionStore {

	/**
	 * Validates the supplied JWT token version against Redis.
	 * Implementations must fail closed without querying the Auth database.
	 */
	ValidationStatus validateTokenVersion(UUID userId, long tokenVersion);

	enum ValidationStatus {
		VALID,
		REVOKED,
		UNAVAILABLE
	}
}
