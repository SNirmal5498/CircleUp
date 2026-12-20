package com.circleup.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request payload for resetting a password with a single-use recovery token.
 */
public record ResetPasswordRequest(
		@NotBlank(message = "Reset token must not be blank")
		@Size(max = 256, message = "Reset token is invalid")
		String token,

		@NotBlank(message = "New password must not be blank")
		@Size(min = 8, max = 72, message = "New password must be between 8 and 72 characters")
		@MaxUtf8Bytes(value = 72, message = "New password must not exceed 72 UTF-8 bytes")
		String newPassword
) {

	@Override
	public String toString() {
		return "ResetPasswordRequest{token='[REDACTED]', newPassword='[REDACTED]'}";
	}
}
