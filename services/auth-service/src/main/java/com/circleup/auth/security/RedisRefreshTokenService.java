package com.circleup.auth.security;

import com.circleup.auth.config.RateLimitProperties;
import com.circleup.auth.config.RefreshTokenProperties;
import com.circleup.auth.exception.InvalidRefreshTokenException;
import com.circleup.auth.exception.RefreshTokenReuseException;
import com.circleup.auth.exception.RefreshTokenServiceUnavailableException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Redis-backed opaque refresh-token store with SHA-256 hashed keys, atomic Lua rotation,
 * family-wide reuse detection, and FAIL_CLOSED behavior when Redis is unavailable.
 * Never logs raw tokens, passwords, or user emails.
 */
@Service
public class RedisRefreshTokenService implements RefreshTokenStore {

	private static final int TOKEN_BYTES = 32;
	private static final String INVALID_TOKEN_MESSAGE = "Refresh token is invalid or expired.";
	private static final String UNAVAILABLE_MESSAGE =
			"Session service is temporarily unavailable. Please try again shortly.";
	private static final Logger log = LoggerFactory.getLogger(RedisRefreshTokenService.class);

	private static final DefaultRedisScript<Long> ISSUE_SCRIPT = createIssueScript();
	private static final DefaultRedisScript<String> ROTATE_SCRIPT = createRotateScript();
	private static final DefaultRedisScript<Long> REVOKE_FAMILY_SCRIPT = createRevokeFamilyScript();
	private static final DefaultRedisScript<Long> REVOKE_BY_TOKEN_SCRIPT = createRevokeByTokenScript();
	private static final DefaultRedisScript<Long> REVOKE_ALL_FOR_USER_SCRIPT = createRevokeAllForUserScript();

	private final StringRedisTemplate redisTemplate;
	private final RefreshTokenProperties properties;
	private final RateLimitProperties rateLimitProperties;
	private final Clock clock;
	private final SecureRandom secureRandom = new SecureRandom();

	@Autowired
	public RedisRefreshTokenService(
			StringRedisTemplate redisTemplate,
			RefreshTokenProperties properties,
			RateLimitProperties rateLimitProperties
	) {
		this(redisTemplate, properties, rateLimitProperties, Clock.systemUTC());
	}

	public RedisRefreshTokenService(
			StringRedisTemplate redisTemplate,
			RefreshTokenProperties properties,
			Clock clock
	) {
		this(redisTemplate, properties, new RateLimitProperties(), clock);
	}

	public RedisRefreshTokenService(
			StringRedisTemplate redisTemplate,
			RefreshTokenProperties properties,
			RateLimitProperties rateLimitProperties,
			Clock clock
	) {
		this.redisTemplate = Objects.requireNonNull(redisTemplate, "redisTemplate must not be null");
		this.properties = Objects.requireNonNull(properties, "properties must not be null");
		this.rateLimitProperties = Objects.requireNonNull(rateLimitProperties, "rateLimitProperties must not be null");
		this.clock = Objects.requireNonNull(clock, "clock must not be null");
	}

	@Override
	public IssuedRefreshToken issue(UUID userId) {
		Objects.requireNonNull(userId, "userId must not be null");
		long ttlMillis = Math.max(1_000L, properties.getExpiration().toMillis());
		long nowMillis = clock.instant().toEpochMilli();
		long expiresAtMillis = nowMillis + ttlMillis;
		String familyId = UUID.randomUUID().toString();
		String rawToken = generateOpaqueToken();
		String tokenHash = hashToken(rawToken);

		try {
			redisTemplate.execute(
					ISSUE_SCRIPT,
					List.of(tokenKey(tokenHash), familyKey(familyId), userFamiliesKey(userId)),
					userId.toString(),
					familyId,
					String.valueOf(expiresAtMillis),
					String.valueOf(ttlMillis),
					tokenHash
			);
			return new IssuedRefreshToken(rawToken, familyId, Duration.ofMillis(ttlMillis));
		} catch (DataAccessException ex) {
			if (rateLimitProperties.getFailurePolicy() == RateLimitProperties.FailurePolicy.FAIL_OPEN) {
				log.error("Redis session store unavailable during issue (policy=FAIL_OPEN, error={})",
						ex.getClass().getSimpleName());
				return null;
			}
			log.error("Redis session store unavailable during issue (policy=FAIL_CLOSED, error={})",
					ex.getClass().getSimpleName());
			throw new RefreshTokenServiceUnavailableException(UNAVAILABLE_MESSAGE);
		}
	}

	@Override
	public RotationResult rotate(String rawToken) {
		if (rawToken == null || rawToken.isBlank()) {
			throw new InvalidRefreshTokenException(INVALID_TOKEN_MESSAGE);
		}

		String oldHash = hashToken(rawToken);
		String nextRawToken = generateOpaqueToken();
		String nextHash = hashToken(nextRawToken);
		long nowMillis = clock.instant().toEpochMilli();

		String result;
		try {
			result = redisTemplate.execute(
					ROTATE_SCRIPT,
					List.of(tokenKey(oldHash), tokenKey(nextHash)),
					keyPrefix(),
					oldHash,
					nextHash,
					String.valueOf(nowMillis)
			);
		} catch (DataAccessException ex) {
			log.error("Redis session store unavailable during rotate (error={})", ex.getClass().getSimpleName());
			throw new RefreshTokenServiceUnavailableException(UNAVAILABLE_MESSAGE);
		}

		if (result == null || "MISSING".equals(result) || "EXPIRED".equals(result)) {
			throw new InvalidRefreshTokenException(INVALID_TOKEN_MESSAGE);
		}

		if (result.startsWith("REUSED:")) {
			String familyId = result.substring("REUSED:".length());
			log.warn("Refresh token reuse detected; family revoked (familyIdHash={})",
					RateLimitSupport.sha256Hex(familyId).substring(0, 12));
			throw new RefreshTokenReuseException(INVALID_TOKEN_MESSAGE);
		}

		if (result.startsWith("REVOKED:")) {
			throw new InvalidRefreshTokenException(INVALID_TOKEN_MESSAGE);
		}

		if (!result.startsWith("OK:")) {
			throw new InvalidRefreshTokenException(INVALID_TOKEN_MESSAGE);
		}

		String[] parts = result.split(":", 4);
		if (parts.length != 4) {
			throw new InvalidRefreshTokenException(INVALID_TOKEN_MESSAGE);
		}

		UUID userId;
		long remainingMillis;
		try {
			userId = UUID.fromString(parts[1]);
			remainingMillis = Long.parseLong(parts[3]);
		} catch (IllegalArgumentException ex) {
			throw new InvalidRefreshTokenException(INVALID_TOKEN_MESSAGE);
		}

		return new RotationResult(
				userId,
				parts[2],
				nextRawToken,
				Duration.ofMillis(Math.max(1_000L, remainingMillis))
		);
	}

	@Override
	public void revokeByRawToken(String rawToken) {
		if (rawToken == null || rawToken.isBlank()) {
			return;
		}
		String tokenHash = hashToken(rawToken);
		try {
			redisTemplate.execute(
					REVOKE_BY_TOKEN_SCRIPT,
					List.of(tokenKey(tokenHash)),
					keyPrefix()
			);
		} catch (DataAccessException ex) {
			log.error("Redis session store unavailable during revokeByRawToken (error={})",
					ex.getClass().getSimpleName());
			throw new RefreshTokenServiceUnavailableException(UNAVAILABLE_MESSAGE);
		}
	}

	@Override
	public void revokeFamily(String familyId) {
		if (familyId == null || familyId.isBlank()) {
			return;
		}
		try {
			redisTemplate.execute(
					REVOKE_FAMILY_SCRIPT,
					List.of(familyKey(familyId)),
					keyPrefix()
			);
		} catch (DataAccessException ex) {
			log.error("Redis session store unavailable during revokeFamily (error={})",
					ex.getClass().getSimpleName());
			throw new RefreshTokenServiceUnavailableException(UNAVAILABLE_MESSAGE);
		}
	}

	@Override
	public void revokeAllForUser(UUID userId) {
		if (userId == null) {
			return;
		}
		try {
			redisTemplate.execute(
					REVOKE_ALL_FOR_USER_SCRIPT,
					List.of(userFamiliesKey(userId)),
					keyPrefix()
			);
		} catch (DataAccessException ex) {
			log.error("Redis session store unavailable during revokeAllForUser (error={})",
					ex.getClass().getSimpleName());
			throw new RefreshTokenServiceUnavailableException(UNAVAILABLE_MESSAGE);
		}
	}

	private String generateOpaqueToken() {
		byte[] bytes = new byte[TOKEN_BYTES];
		secureRandom.nextBytes(bytes);
		return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
	}

	private String tokenKey(String tokenHash) {
		return keyPrefix() + ":rt:" + tokenHash;
	}

	private String familyKey(String familyId) {
		return keyPrefix() + ":rtf:" + familyId;
	}

	private String userFamiliesKey(UUID userId) {
		return keyPrefix() + ":rtu:" + userId;
	}

	private String keyPrefix() {
		return (properties.getKeyPrefix() == null || properties.getKeyPrefix().isBlank())
				? "circleup:auth"
				: properties.getKeyPrefix().trim();
	}

	private static String hashToken(String rawToken) {
		return RateLimitSupport.sha256Hex(rawToken);
	}

	private static DefaultRedisScript<Long> createIssueScript() {
		DefaultRedisScript<Long> script = new DefaultRedisScript<>();
		script.setResultType(Long.class);
		script.setScriptText("""
				local tokenKey = KEYS[1]
				local familyKey = KEYS[2]
				local userFamiliesKey = KEYS[3]
				local userId = ARGV[1]
				local familyId = ARGV[2]
				local expiresAt = ARGV[3]
				local ttlMs = tonumber(ARGV[4])
				local tokenHash = ARGV[5]

				redis.call('HSET', tokenKey, 'userId', userId, 'familyId', familyId, 'status', 'ACTIVE', 'expiresAt', expiresAt)
				redis.call('PEXPIRE', tokenKey, ttlMs)
				redis.call('SADD', familyKey, tokenHash)
				redis.call('PEXPIRE', familyKey, ttlMs)
				redis.call('SADD', userFamiliesKey, familyId)
				redis.call('PEXPIRE', userFamiliesKey, ttlMs)
				return 1
				""");
		return script;
	}

	private static DefaultRedisScript<String> createRotateScript() {
		DefaultRedisScript<String> script = new DefaultRedisScript<>();
		script.setResultType(String.class);
		script.setScriptText("""
				local oldKey = KEYS[1]
				local newKey = KEYS[2]
				local prefix = ARGV[1]
				local oldHash = ARGV[2]
				local newHash = ARGV[3]
				local nowMs = tonumber(ARGV[4])

				if redis.call('EXISTS', oldKey) == 0 then
				    return 'MISSING'
				end

				local status = redis.call('HGET', oldKey, 'status')
				local userId = redis.call('HGET', oldKey, 'userId')
				local familyId = redis.call('HGET', oldKey, 'familyId')
				local expiresAt = tonumber(redis.call('HGET', oldKey, 'expiresAt') or '0')

				local familyKey = prefix .. ':rtf:' .. (familyId or '')

				if status == 'USED' then
				    local members = redis.call('SMEMBERS', familyKey)
				    for _, memberHash in ipairs(members) do
				        local memberKey = prefix .. ':rt:' .. memberHash
				        if redis.call('EXISTS', memberKey) == 1 then
				            redis.call('HSET', memberKey, 'status', 'REVOKED')
				        end
				    end
				    return 'REUSED:' .. (familyId or '')
				end

				if status == 'REVOKED' then
				    return 'REVOKED:' .. (familyId or '')
				end

				local remainingMs = expiresAt - nowMs
				if not userId or not familyId or remainingMs <= 0 then
				    return 'EXPIRED'
				end

				redis.call('HSET', oldKey, 'status', 'USED')
				redis.call('HSET', newKey, 'userId', userId, 'familyId', familyId, 'status', 'ACTIVE', 'expiresAt', tostring(expiresAt))
				redis.call('PEXPIRE', newKey, remainingMs)
				redis.call('SADD', familyKey, newHash)
				redis.call('PEXPIRE', familyKey, remainingMs)

				return 'OK:' .. userId .. ':' .. familyId .. ':' .. tostring(remainingMs)
				""");
		return script;
	}

	private static DefaultRedisScript<Long> createRevokeFamilyScript() {
		DefaultRedisScript<Long> script = new DefaultRedisScript<>();
		script.setResultType(Long.class);
		script.setScriptText("""
				local familyKey = KEYS[1]
				local prefix = ARGV[1]
				local members = redis.call('SMEMBERS', familyKey)
				local count = 0
				for _, memberHash in ipairs(members) do
				    local memberKey = prefix .. ':rt:' .. memberHash
				    if redis.call('EXISTS', memberKey) == 1 then
				        redis.call('HSET', memberKey, 'status', 'REVOKED')
				        count = count + 1
				    end
				end
				return count
				""");
		return script;
	}

	private static DefaultRedisScript<Long> createRevokeByTokenScript() {
		DefaultRedisScript<Long> script = new DefaultRedisScript<>();
		script.setResultType(Long.class);
		script.setScriptText("""
				local tokenKey = KEYS[1]
				local prefix = ARGV[1]
				if redis.call('EXISTS', tokenKey) == 0 then
				    return 0
				end
				local familyId = redis.call('HGET', tokenKey, 'familyId')
				if not familyId or familyId == '' then
				    redis.call('HSET', tokenKey, 'status', 'REVOKED')
				    return 1
				end
				local familyKey = prefix .. ':rtf:' .. familyId
				local members = redis.call('SMEMBERS', familyKey)
				local count = 0
				for _, memberHash in ipairs(members) do
				    local memberKey = prefix .. ':rt:' .. memberHash
				    if redis.call('EXISTS', memberKey) == 1 then
				        redis.call('HSET', memberKey, 'status', 'REVOKED')
				        count = count + 1
				    end
				end
				return count
				""");
		return script;
	}

	private static DefaultRedisScript<Long> createRevokeAllForUserScript() {
		DefaultRedisScript<Long> script = new DefaultRedisScript<>();
		script.setResultType(Long.class);
		script.setScriptText("""
				local userFamiliesKey = KEYS[1]
				local prefix = ARGV[1]
				local families = redis.call('SMEMBERS', userFamiliesKey)
				local revokedCount = 0
				for _, familyId in ipairs(families) do
				    local familyKey = prefix .. ':rtf:' .. familyId
				    local members = redis.call('SMEMBERS', familyKey)
				    for _, memberHash in ipairs(members) do
				        local memberKey = prefix .. ':rt:' .. memberHash
				        if redis.call('EXISTS', memberKey) == 1 then
				            redis.call('HSET', memberKey, 'status', 'REVOKED')
				            revokedCount = revokedCount + 1
				        end
				    end
				end
				redis.call('DEL', userFamiliesKey)
				return revokedCount
				""");
		return script;
	}
}
