package com.circleup.event.security;

import java.util.UUID;

/**
 * Validates incoming JWT access token versions against Redis.
 */
public interface AccessTokenVersionStore {

    /**
     * Validates the supplied JWT token version against Redis.
     * Implementations must fail closed without querying Auth database.
     */
    ValidationStatus validateTokenVersion(UUID userId, long tokenVersion);

    enum ValidationStatus {
        VALID,
        REVOKED,
        UNAVAILABLE
    }
}