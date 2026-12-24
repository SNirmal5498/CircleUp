package com.circleup.user_service.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuration properties for Auth Service's Redis token-version store.
 *
 * Contract:
 * - Key format: {@code ${AUTH_TOKEN_VERSION_KEY_PREFIX:-circleup:auth}:tv:<userId>}
 * - Legacy fallback: {@code AUTH_REFRESH_TOKEN_KEY_PREFIX} (deprecated; prefer {@code AUTH_TOKEN_VERSION_KEY_PREFIX}).
 * - Blank or unset prefix falls back to {@code circleup:auth} (matching shell {@code :-}).
 */
@ConfigurationProperties(prefix = "circleup.auth.token-version")
public record TokenVersionProperties(String keyPrefix) {

    public static final String DEFAULT_KEY_PREFIX = "circleup:auth";

    public TokenVersionProperties {
        if (keyPrefix == null || keyPrefix.isBlank()) {
            keyPrefix = DEFAULT_KEY_PREFIX;
        }
    }
}
