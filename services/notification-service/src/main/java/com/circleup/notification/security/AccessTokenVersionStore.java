package com.circleup.notification.security;

import java.util.UUID;

/**
 * Read-only contract for validating a JWT's {@code ver} claim against Auth Service's Valkey store.
 */
public interface AccessTokenVersionStore {

	enum ValidationStatus {
		VALID,
		REVOKED,
		UNAVAILABLE
	}

	ValidationStatus validateTokenVersion(UUID userId, long tokenVersion);
}
