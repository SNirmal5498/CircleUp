package com.circleup.event.security;

import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.core.Authentication;

import java.util.UUID;

/**
 * Extracts the verified caller UUID from Spring Security authentication.
 */
public final class AuthenticatedUserSupport {

    private AuthenticatedUserSupport() {
    }

    public static UUID requireUserId(Authentication authentication) {

        if (authentication == null
                || !authentication.isAuthenticated()
                || authentication.getName() == null
                || authentication.getName().isBlank()) {

            throw new InsufficientAuthenticationException(
                    "Authenticated user identity is required.");
        }

        try {
            return UUID.fromString(authentication.getName().trim());

        } catch (IllegalArgumentException ex) {

            throw new InsufficientAuthenticationException(
                    "Authenticated user subject must be a valid UUID.",
                    ex);
        }
    }
}