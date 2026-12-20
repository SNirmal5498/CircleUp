package com.circleup.auth.exception;

/**
 * Thrown when a previously rotated refresh token is replayed, triggering family-wide revocation.
 * Extends InvalidRefreshTokenException so public API error responses remain indistinguishable (401 INVALID_REFRESH_TOKEN).
 */
public class RefreshTokenReuseException extends InvalidRefreshTokenException {

	public RefreshTokenReuseException(String message) {
		super(message);
	}
}
