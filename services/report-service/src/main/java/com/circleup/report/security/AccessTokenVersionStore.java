package com.circleup.report.security;

import java.util.UUID;

public interface AccessTokenVersionStore {

	enum ValidationStatus {
		VALID,
		REVOKED,
		UNAVAILABLE
	}

	ValidationStatus validateTokenVersion(UUID userId, long tokenVersion);
}
