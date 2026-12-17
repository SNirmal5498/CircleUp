package com.circleup.auth.dto;

import java.util.List;

/**
 * Identity summary for the currently authenticated caller, derived strictly from the JWT SecurityContext.
 */
public record CurrentUserResponse(
		String id,
		List<String> roles
) {

	public CurrentUserResponse {
		roles = roles == null ? List.of() : List.copyOf(roles);
	}
}
