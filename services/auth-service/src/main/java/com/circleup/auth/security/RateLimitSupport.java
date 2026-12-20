package com.circleup.auth.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * Shared helpers for Redis key hashing, safe IP log hashing, and retry-after calculations.
 */
final class RateLimitSupport {

	private static final HexFormat HEX_FORMAT = HexFormat.of();

	private RateLimitSupport() {
	}

	static long ceilSeconds(long millis) {
		if (millis <= 0L) {
			return 1L;
		}
		return Math.max(1L, (millis + 999L) / 1000L);
	}

	/**
	 * Produces a fixed-length SHA-256 hex digest so raw emails, IPs, or tokens never appear in Redis keys.
	 */
	static String sha256Hex(String value) {
		try {
			MessageDigest digest = MessageDigest.getInstance("SHA-256");
			byte[] hash = digest.digest((value != null ? value : "").getBytes(StandardCharsets.UTF_8));
			return HEX_FORMAT.formatHex(hash);
		} catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException("SHA-256 algorithm is unavailable", ex);
		}
	}

	/**
	 * Returns a short, non-reversible SHA-256 digest of a client IP for safe diagnostic logging.
	 */
	static String ipLogHash(String clientIp) {
		String safeIp = (clientIp == null || clientIp.isBlank()) ? "unknown" : clientIp.trim();
		return sha256Hex(safeIp).substring(0, 12);
	}
}
