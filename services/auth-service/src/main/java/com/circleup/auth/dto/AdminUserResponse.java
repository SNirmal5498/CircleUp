package com.circleup.auth.dto;

import com.circleup.auth.model.AuthUser;

import java.time.Instant;
import java.util.UUID;

/**
 * Safe administrative projection of an AuthUser account.
 * Never exposes password hashes, JWTs, refresh tokens, verification tokens, or reset tokens.
 */
public record AdminUserResponse(
		UUID id,
		String email,
		String role,
		boolean enabled,
		boolean emailVerified,
		Instant createdAt,
		Instant updatedAt
) {
	public static AdminUserResponse from(AuthUser user) {
		return new AdminUserResponse(
				user.getId(),
				user.getEmail(),
				user.getRole().name(),
				user.isEnabled(),
				user.isEmailVerified(),
				user.getCreatedAt(),
				user.getUpdatedAt()
		);
	}
}
