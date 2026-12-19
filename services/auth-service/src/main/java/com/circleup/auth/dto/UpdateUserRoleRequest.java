package com.circleup.auth.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * Request body for changing a user's platform role.
 */
public record UpdateUserRoleRequest(
		@NotBlank(message = "role is required.")
		String role
) {
}
