package com.circleup.user_service.security;

import java.util.Optional;
import java.util.UUID;

/**
 * Read-only port for looking up Auth Service's token-version string for a user.
 *
 * Confirmed Redis contract:
 * - Host: {@code redis}, Port: {@code 6379}, Database: {@code 0}, Network: {@code circleup-net}
 * - Key: {@code ${AUTH_REFRESH_TOKEN_KEY_PREFIX:-circleup:auth}:tv:<canonical-lowercase-uuid>}
 * - Value: decimal non-negative long string, or literal {@code DISABLED}
 * - No TTL; Auth Service is the sole writer.
 * - Read using Redis {@code GET} ONLY. Implementations must NEVER write,
 *   delete, expire, or overwrite keys.
 */
public interface TokenVersionStore {

    /**
     * Performs a read-only lookup for {@code userId}'s raw token-version value.
     *
     * @return the stored string value, or {@link Optional#empty()} if the key does not exist.
     * @throws TokenVersionCheckUnavailableException if Redis is unreachable or fails.
     */
    Optional<String> getTokenVersionValue(UUID userId);
}
