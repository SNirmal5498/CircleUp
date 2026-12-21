package com.circleup.group_service.security;

import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.core.Authentication;

import java.util.UUID;

/**
 * Extracts the authenticated caller's canonical UUID from Spring Security's validated JWT principal.
 */
public final class AuthenticatedUserSupport {

	private AuthenticatedUserSupport() {
	}

	public static UUID requireUserId(Authentication authentication) {
		if (authentication == null || !authentication.isAuthenticated() || authentication.getName() == null) {
			throw new InsufficientAuthenticationException("Authentication is required.");
		}
		try {
			return UUID.fromString(authentication.getName().trim());
		} catch (IllegalArgumentException ex) {
			throw new InsufficientAuthenticationException("Authenticated principal must be a valid UUID.", ex);
		}
	}

	public static String requireUserIdString(Authentication authentication) {
		return requireUserId(authentication).toString();
	}
}
