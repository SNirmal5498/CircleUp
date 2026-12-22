package com.circleup.media.security;

import java.util.UUID;

/**
 * Read-only contract for validating a JWT's {@code ver} claim against Auth Service's Redis store.
 */
public interface AccessTokenVersionStore {

	enum ValidationStatus {
		VALID,
		REVOKED,
		UNAVAILABLE
	}

	ValidationStatus validateTokenVersion(UUID userId, long tokenVersion);
}
