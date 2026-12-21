package com.circleup.group_service.security;

import java.util.UUID;

/**
 * Read-only access-token version store backed by Auth Service's Redis keys.
 */
public interface AccessTokenVersionStore {

	enum ValidationStatus {
		VALID,
		REVOKED,
		UNAVAILABLE
	}

	ValidationStatus validateTokenVersion(UUID userId, long tokenVersion);
}
