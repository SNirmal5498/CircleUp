package com.circleup.auth.security;

import com.circleup.auth.config.RateLimitProperties;
import com.circleup.auth.exception.RateLimitServiceUnavailableException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Redis-backed distributed sliding-window rate limiter using atomic Lua execution.
 */
@Component
public class RedisSlidingWindowRateLimiter implements RateLimiter {

	private static final Logger log = LoggerFactory.getLogger(RedisSlidingWindowRateLimiter.class);
	private static final String UNAVAILABLE_MESSAGE =
			"Authentication rate-limiting service is temporarily unavailable. Please try again later.";

	private static final DefaultRedisScript<List> SLIDING_WINDOW_SCRIPT = createSlidingWindowScript();

	private final StringRedisTemplate redisTemplate;
	private final RateLimitProperties properties;
	private final Clock clock;

	@Autowired
	public RedisSlidingWindowRateLimiter(StringRedisTemplate redisTemplate, RateLimitProperties properties) {
		this(redisTemplate, properties, Clock.systemUTC());
	}

	public RedisSlidingWindowRateLimiter(
			StringRedisTemplate redisTemplate,
			RateLimitProperties properties,
			Clock clock
	) {
		this.redisTemplate = Objects.requireNonNull(redisTemplate, "redisTemplate must not be null");
		this.properties = Objects.requireNonNull(properties, "properties must not be null");
		this.clock = Objects.requireNonNull(clock, "clock must not be null");
	}

	@Override
	public RateLimitDecision tryAcquire(String endpoint, String clientIp, int maxRequests, Duration window) {
		if (!properties.isEnabled()) {
			return RateLimitDecision.permitted();
		}

		long nowMillis = clock.instant().toEpochMilli();
		long windowMillis = Math.max(1L, window.toMillis());
		String redisKey = buildKey(endpoint, clientIp);
		String member = nowMillis + ":" + UUID.randomUUID();

		try {
			@SuppressWarnings("unchecked")
			List<Object> result = redisTemplate.execute(
					SLIDING_WINDOW_SCRIPT,
					List.of(redisKey),
					String.valueOf(nowMillis),
					String.valueOf(windowMillis),
					String.valueOf(maxRequests),
					member
			);

			if (result == null || result.size() < 2) {
				throw new IllegalStateException("Unexpected Redis rate-limit script response.");
			}

			long allowedFlag = toLong(result.get(0));
			if (allowedFlag == 1L) {
				return RateLimitDecision.permitted();
			}

			long retryMillis = Math.max(1L, toLong(result.get(1)));
			return RateLimitDecision.rejected(RateLimitSupport.ceilSeconds(retryMillis));
		} catch (DataAccessException | IllegalStateException ex) {
			return handleRedisFailure(endpoint, ex);
		}
	}

	private RateLimitDecision handleRedisFailure(String endpoint, RuntimeException ex) {
		if (properties.getFailurePolicy() == RateLimitProperties.FailurePolicy.FAIL_OPEN) {
			log.error("Redis rate limiter unavailable on endpoint={} (policy=FAIL_OPEN, error={})",
					endpoint, ex.getClass().getSimpleName());
			return RateLimitDecision.permitted();
		}

		log.error("Redis rate limiter unavailable on endpoint={} (policy=FAIL_CLOSED, error={})",
				endpoint, ex.getClass().getSimpleName());
		throw new RateLimitServiceUnavailableException(UNAVAILABLE_MESSAGE);
	}

	private String buildKey(String endpoint, String clientIp) {
		String prefix = (properties.getKeyPrefix() == null || properties.getKeyPrefix().isBlank())
				? "circleup:auth"
				: properties.getKeyPrefix().trim();
		String safeIp = (clientIp == null || clientIp.isBlank()) ? "unknown" : clientIp.trim();
		return prefix + ":rl:" + endpoint + ":" + RateLimitSupport.sha256Hex(safeIp);
	}

	private static long toLong(Object value) {
		if (value instanceof Number number) {
			return number.longValue();
		}
		return Long.parseLong(String.valueOf(value));
	}

	private static DefaultRedisScript<List> createSlidingWindowScript() {
		DefaultRedisScript<List> script = new DefaultRedisScript<>();
		script.setResultType(List.class);
		script.setScriptText("""
				local key = KEYS[1]
				local now = tonumber(ARGV[1])
				local window = tonumber(ARGV[2])
				local limit = tonumber(ARGV[3])
				local member = ARGV[4]

				local cutoff = now - window
				redis.call('ZREMRANGEBYSCORE', key, '-inf', cutoff)
				local count = redis.call('ZCARD', key)

				if count >= limit then
				    local oldest = redis.call('ZRANGE', key, 0, 0, 'WITHSCORES')
				    local retryMs = window
				    if oldest[2] ~= nil then
				        retryMs = math.max(1, (tonumber(oldest[2]) + window) - now)
				    end
				    local ttl = redis.call('PTTL', key)
				    if ttl < 0 then
				        redis.call('PEXPIRE', key, window)
				    end
				    return {0, retryMs}
				end

				redis.call('ZADD', key, now, member)
				redis.call('PEXPIRE', key, window)
				return {1, 0}
				""");
		return script;
	}
}
