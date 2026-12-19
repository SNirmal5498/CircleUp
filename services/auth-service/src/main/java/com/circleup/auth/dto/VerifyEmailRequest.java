package com.circleup.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request payload for verifying an email address using a single-use token.
 */
public record VerifyEmailRequest(
		@NotBlank(message = "Verification token must not be blank")
		@Size(max = 256, message = "Verification token is invalid")
		String token
) {

	@Override
	public String toString() {
		return "VerifyEmailRequest{token='[REDACTED]'}";
	}
}
