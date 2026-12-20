package com.circleup.auth.security;

import com.circleup.auth.config.RateLimitProperties;
import com.circleup.auth.exception.RateLimitExceededException;
import com.circleup.auth.exception.RateLimitServiceUnavailableException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * Redis-backed distributed brute-force tracker enforcing per-(clientIp, email) cooldowns.
 * Uses SHA-256 key digests and never logs emails, passwords, or tokens.
 */
@Service
public class RedisLoginAttemptService implements LoginAttemptTracker {

	public static final String LOGIN_ATTEMPTS_EXCEEDED_CODE = "LOGIN_ATTEMPTS_EXCEEDED";
	private static final String BLOCKED_MESSAGE = "Too many failed login attempts. Please try again later.";
	private static final String UNAVAILABLE_MESSAGE =
			"Authentication brute-force protection service is temporarily unavailable. Please try again later.";
	private static final Logger log = LoggerFactory.getLogger(RedisLoginAttemptService.class);

	private static final DefaultRedisScript<Long> RECORD_FAILURE_SCRIPT = createRecordFailureScript();

	private final StringRedisTemplate redisTemplate;
	private final RateLimitProperties properties;
	private final Clock clock;

	@Autowired
	public RedisLoginAttemptService(StringRedisTemplate redisTemplate, RateLimitProperties properties) {
		this(redisTemplate, properties, Clock.systemUTC());
	}

	public RedisLoginAttemptService(
			StringRedisTemplate redisTemplate,
			RateLimitProperties properties,
			Clock clock
	) {
		this.redisTemplate = Objects.requireNonNull(redisTemplate, "redisTemplate must not be null");
		this.properties = Objects.requireNonNull(properties, "properties must not be null");
		this.clock = Objects.requireNonNull(clock, "clock must not be null");
	}

	@Override
	public void assertNotBlocked(String clientIp, String normalizedEmail) {
		if (!properties.isEnabled()) {
			return;
		}

		String blockKey = buildBlockKey(clientIp, normalizedEmail);
		try {
			Long ttlMillis = redisTemplate.getExpire(blockKey, TimeUnit.MILLISECONDS);
			if (ttlMillis == null || ttlMillis == -2L) {
				return;
			}
			long retryAfterSeconds = ttlMillis > 0L
					? RateLimitSupport.ceilSeconds(ttlMillis)
					: Math.max(1L, properties.getBruteForce().getCooldown().toSeconds());
			throw new RateLimitExceededException(LOGIN_ATTEMPTS_EXCEEDED_CODE, BLOCKED_MESSAGE, retryAfterSeconds);
		} catch (DataAccessException ex) {
			handleRedisFailure("assertNotBlocked", ex);
		}
	}

	@Override
	public void recordFailure(String clientIp, String normalizedEmail) {
		if (!properties.isEnabled()) {
			return;
		}

		RateLimitProperties.BruteForceConfig config = properties.getBruteForce();
		long nowMillis = clock.instant().toEpochMilli();
		long failureWindowMillis = Math.max(1L, config.getFailureWindow().toMillis());
		long cooldownMillis = Math.max(1L, config.getCooldown().toMillis());
		String failKey = buildFailKey(clientIp, normalizedEmail);
		String blockKey = buildBlockKey(clientIp, normalizedEmail);
		String member = nowMillis + ":" + UUID.randomUUID();

		try {
			Long activated = redisTemplate.execute(
					RECORD_FAILURE_SCRIPT,
					List.of(failKey, blockKey),
					String.valueOf(nowMillis),
					String.valueOf(failureWindowMillis),
					String.valueOf(config.getMaxFailedAttempts()),
					String.valueOf(cooldownMillis),
					member
			);

			if (activated != null && activated == 1L) {
				log.warn("Login brute-force cooldown activated for clientIpHash={} cooldownSeconds={}",
						RateLimitSupport.ipLogHash(clientIp), Math.max(1L, config.getCooldown().toSeconds()));
			}
		} catch (DataAccessException ex) {
			handleRedisFailure("recordFailure", ex);
		}
	}

	@Override
	public void recordSuccess(String clientIp, String normalizedEmail) {
		if (!properties.isEnabled()) {
			return;
		}

		String failKey = buildFailKey(clientIp, normalizedEmail);
		String blockKey = buildBlockKey(clientIp, normalizedEmail);
		try {
			redisTemplate.delete(List.of(failKey, blockKey));
		} catch (DataAccessException ex) {
			log.warn("Failed to clear login attempt state in Redis ({})", ex.getClass().getSimpleName());
		}
	}

	private void handleRedisFailure(String operation, DataAccessException ex) {
		if (properties.getFailurePolicy() == RateLimitProperties.FailurePolicy.FAIL_OPEN) {
			log.error("Redis brute-force store unavailable during {} (policy=FAIL_OPEN, error={})",
					operation, ex.getClass().getSimpleName());
			return;
		}
		log.error("Redis brute-force store unavailable during {} (policy=FAIL_CLOSED, error={})",
				operation, ex.getClass().getSimpleName());
		throw new RateLimitServiceUnavailableException(UNAVAILABLE_MESSAGE);
	}

	private String buildFailKey(String clientIp, String normalizedEmail) {
		return keyPrefix() + ":bf:fail:" + identifierHash(clientIp, normalizedEmail);
	}

	private String buildBlockKey(String clientIp, String normalizedEmail) {
		return keyPrefix() + ":bf:block:" + identifierHash(clientIp, normalizedEmail);
	}

	private String keyPrefix() {
		return (properties.getKeyPrefix() == null || properties.getKeyPrefix().isBlank())
				? "circleup:auth"
				: properties.getKeyPrefix().trim();
	}

	private static String identifierHash(String clientIp, String normalizedEmail) {
		String raw = sanitizeIp(clientIp) + "|" + (normalizedEmail != null ? normalizedEmail : "");
		return RateLimitSupport.sha256Hex(raw);
	}

	private static String sanitizeIp(String clientIp) {
		return (clientIp == null || clientIp.isBlank()) ? "unknown" : clientIp.trim();
	}

	private static DefaultRedisScript<Long> createRecordFailureScript() {
		DefaultRedisScript<Long> script = new DefaultRedisScript<>();
		script.setResultType(Long.class);
		script.setScriptText("""
				local failKey = KEYS[1]
				local blockKey = KEYS[2]
				local now = tonumber(ARGV[1])
				local failureWindow = tonumber(ARGV[2])
				local maxFailures = tonumber(ARGV[3])
				local cooldownMs = tonumber(ARGV[4])
				local member = ARGV[5]

				if redis.call('EXISTS', blockKey) == 1 then
				    return 0
				end

				local cutoff = now - failureWindow
				redis.call('ZREMRANGEBYSCORE', failKey, '-inf', cutoff)
				redis.call('ZADD', failKey, now, member)
				redis.call('PEXPIRE', failKey, failureWindow)

				local count = redis.call('ZCARD', failKey)
				if count >= maxFailures then
				    redis.call('SET', blockKey, '1', 'PX', cooldownMs)
				    redis.call('DEL', failKey)
				    return 1
				end

				return 0
				""");
		return script;
	}
}
