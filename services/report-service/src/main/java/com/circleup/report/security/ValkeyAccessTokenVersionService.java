package com.circleup.report.security;

import com.circleup.report.config.JwtProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.util.Objects;
import java.util.UUID;

/**
 * Read-only Valkey token-version validator matching Auth Service's {@code <prefix>:tv:<userId>} contract.
 * Report Service never writes or deletes Auth-owned keys.
 * Missing, disabled, mismatched, or corrupt values fail closed as {@link ValidationStatus#REVOKED};
 * Valkey outages return {@link ValidationStatus#UNAVAILABLE} (HTTP 503).
 */
@Service
public class ValkeyAccessTokenVersionService implements AccessTokenVersionStore {

	private static final String DISABLED_MARKER = "DISABLED";
	private static final String DEFAULT_PREFIX = "circleup:auth";
	private static final Logger log = LoggerFactory.getLogger(ValkeyAccessTokenVersionService.class);

	private final StringRedisTemplate redisTemplate;
	private final JwtProperties jwtProperties;

	public ValkeyAccessTokenVersionService(StringRedisTemplate redisTemplate, JwtProperties jwtProperties) {
		this.redisTemplate = Objects.requireNonNull(redisTemplate, "redisTemplate must not be null");
		this.jwtProperties = Objects.requireNonNull(jwtProperties, "jwtProperties must not be null");
	}

	@Override
	public ValidationStatus validateTokenVersion(UUID userId, long tokenVersion) {
		if (userId == null || tokenVersion < 0) {
			return ValidationStatus.REVOKED;
		}
		String cached;
		try {
			cached = redisTemplate.opsForValue().get(versionKey(userId));
		} catch (DataAccessException ex) {
			log.error("Valkey token-version store unavailable during validation (fail-closed, {})",
					ex.getClass().getSimpleName());
			return ValidationStatus.UNAVAILABLE;
		}
		if (cached == null || cached.isBlank() || DISABLED_MARKER.equals(cached)) {
			return ValidationStatus.REVOKED;
		}
		try {
			long authoritativeVersion = Long.parseLong(cached.trim());
			return tokenVersion == authoritativeVersion ? ValidationStatus.VALID : ValidationStatus.REVOKED;
		} catch (NumberFormatException ex) {
			log.warn("Corrupt token-version entry in Valkey; failing closed");
			return ValidationStatus.REVOKED;
		}
	}

	public String versionKey(UUID userId) {
		String configured = jwtProperties.getRevocation() != null
				? jwtProperties.getRevocation().getKeyPrefix()
				: null;
		String prefix = (configured == null || configured.isBlank()) ? DEFAULT_PREFIX : configured.trim();
		return prefix + ":tv:" + userId;
	}
}
