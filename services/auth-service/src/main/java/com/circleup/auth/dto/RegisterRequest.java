package com.circleup.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request payload for registering a new CircleUp user account.
 */
public record RegisterRequest(
		@NotBlank(message = "Email must not be blank")
		@Email(message = "Email must be a valid email address")
		@Size(max = 255, message = "Email must not exceed 255 characters")
		String email,

		@NotBlank(message = "Password must not be blank")
		@Size(min = 8, max = 72, message = "Password must be between 8 and 72 characters")
		@MaxUtf8Bytes(value = 72, message = "Password must not exceed 72 UTF-8 bytes")
		String password,

		@Size(max = 120, message = "Full name must not exceed 120 characters")
		String fullName
) {
	public RegisterRequest(String email, String password) {
		this(email, password, null);
	}
}
