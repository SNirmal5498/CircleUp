package com.circleup.auth.dto;

import java.util.List;

/**
 * Identity summary for the currently authenticated caller, derived strictly from the JWT SecurityContext.
 */
public record CurrentUserResponse(
		String id,
		List<String> roles,
		Boolean emailVerified
) {

	public CurrentUserResponse {
		roles = roles == null ? List.of() : List.copyOf(roles);
	}

	public CurrentUserResponse(String id, List<String> roles) {
		this(id, roles, null);
	}
}
