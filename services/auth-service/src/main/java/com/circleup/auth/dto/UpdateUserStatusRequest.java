package com.circleup.auth.dto;

import jakarta.validation.constraints.NotNull;

/**
 * Request body for enabling or disabling a user account.
 */
public record UpdateUserStatusRequest(
		@NotNull(message = "enabled flag is required.")
		Boolean enabled
) {
}
