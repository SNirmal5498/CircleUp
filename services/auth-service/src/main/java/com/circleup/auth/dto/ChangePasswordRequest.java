package com.circleup.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request payload for changing the authenticated user's password.
 * User identity is always derived from the verified JWT SecurityContext, never from this payload.
 */
public record ChangePasswordRequest(
		@NotBlank(message = "Current password must not be blank")
		@Size(max = 72, message = "Current password must not exceed 72 characters")
		@MaxUtf8Bytes(value = 72, message = "Current password must not exceed 72 UTF-8 bytes")
		String currentPassword,

		@NotBlank(message = "New password must not be blank")
		@Size(min = 8, max = 72, message = "New password must be between 8 and 72 characters")
		@MaxUtf8Bytes(value = 72, message = "New password must not exceed 72 UTF-8 bytes")
		String newPassword
) {

	@Override
	public String toString() {
		return "ChangePasswordRequest{currentPassword='[REDACTED]', newPassword='[REDACTED]'}";
	}
}
