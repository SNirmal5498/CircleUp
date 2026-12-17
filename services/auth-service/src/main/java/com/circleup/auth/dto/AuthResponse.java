package com.circleup.auth.dto;

import java.util.List;
import java.util.UUID;

/**
 * Authentication response containing an access token and non-sensitive user summary.
 */
public record AuthResponse(
		String accessToken,
		String tokenType,
		long expiresInSeconds,
		UserSummary user
) {

	public static AuthResponse bearer(String accessToken, long expiresInSeconds, UserSummary user) {
		return new AuthResponse(accessToken, "Bearer", expiresInSeconds, user);
	}

	/**
	 * Public identity summary returned after authentication; never includes password data.
	 */
	public record UserSummary(
			UUID id,
			String email,
			List<String> roles
	) {
		public UserSummary {
			roles = roles == null ? List.of() : List.copyOf(roles);
		}
	}
}
