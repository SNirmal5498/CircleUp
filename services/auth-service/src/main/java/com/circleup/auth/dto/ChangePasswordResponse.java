package com.circleup.auth.dto;

/**
 * Standardized response returned after a successful password change.
 */
public record ChangePasswordResponse(
		String message
) {
}
