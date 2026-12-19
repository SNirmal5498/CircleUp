package com.circleup.auth.security;

import com.circleup.auth.config.RefreshTokenProperties;
import com.circleup.auth.model.AuthUser;
import com.circleup.auth.repository.AuthUserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.util.Objects;
import java.util.UUID;

/**
 * Redis-backed per-user access-token version store for immediate JWT invalidation.
 * Normal requests perform a single Redis GET without querying PostgreSQL.
 * Cache misses (e.g., cold start or Redis flush) reload authoritative state from PostgreSQL.
 * Redis outages fail closed (UNAVAILABLE) so stale or revoked tokens are never authorized.
 */
@Service
public class RedisAccessTokenVersionService implements AccessTokenVersionStore {

	private static final String DISABLED_MARKER = "DISABLED";
	private static final Logger log = LoggerFactory.getLogger(RedisAccessTokenVersionService.class);

	private final StringRedisTemplate redisTemplate;
	private final AuthUserRepository authUserRepository;
	private final RefreshTokenProperties properties;

	public RedisAccessTokenVersionService(
			StringRedisTemplate redisTemplate,
			AuthUserRepository authUserRepository,
			RefreshTokenProperties properties
	) {
		this.redisTemplate = Objects.requireNonNull(redisTemplate, "redisTemplate must not be null");
		this.authUserRepository = Objects.requireNonNull(authUserRepository, "authUserRepository must not be null");
		this.properties = Objects.requireNonNull(properties, "properties must not be null");
	}

	@Override
	public void syncUserVersion(UUID userId, long tokenVersion, boolean enabled) {
		if (userId == null) {
			return;
		}
		String value = enabled ? String.valueOf(tokenVersion) : DISABLED_MARKER;
		try {
			redisTemplate.opsForValue().set(versionKey(userId), value);
		} catch (DataAccessException ex) {
			log.error("Redis token-version store unavailable during sync ({})", ex.getClass().getSimpleName());
			throw ex;
		}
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
			log.error("Redis token-version store unavailable during validation (fail-closed, {})",
					ex.getClass().getSimpleName());
			return ValidationStatus.UNAVAILABLE;
		}

		if (cached != null) {
			if (DISABLED_MARKER.equals(cached)) {
				return ValidationStatus.REVOKED;
			}
			try {
				long authoritativeVersion = Long.parseLong(cached);
				return tokenVersion == authoritativeVersion ? ValidationStatus.VALID : ValidationStatus.REVOKED;
			} catch (NumberFormatException ex) {
				log.warn("Corrupt token-version entry in Redis; failing closed");
				return ValidationStatus.REVOKED;
			}
		}

		// Cold cache miss only: reload authoritative state from PostgreSQL and repopulate Redis.
		AuthUser user = authUserRepository.findById(userId).orElse(null);
		if (user == null) {
			return ValidationStatus.REVOKED;
		}

		try {
			String value = user.isEnabled() ? String.valueOf(user.getTokenVersion()) : DISABLED_MARKER;
			redisTemplate.opsForValue().set(versionKey(userId), value);
		} catch (DataAccessException ex) {
			log.error("Redis token-version store unavailable during cache backfill (fail-closed, {})",
					ex.getClass().getSimpleName());
			return ValidationStatus.UNAVAILABLE;
		}

		if (!user.isEnabled()) {
			return ValidationStatus.REVOKED;
		}
		return tokenVersion == user.getTokenVersion() ? ValidationStatus.VALID : ValidationStatus.REVOKED;
	}

	private String versionKey(UUID userId) {
		String prefix = (properties.getKeyPrefix() == null || properties.getKeyPrefix().isBlank())
				? "circleup:auth"
				: properties.getKeyPrefix().trim();
		return prefix + ":tv:" + userId;
	}
}
