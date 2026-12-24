package com.circleup.report.service;

import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

/**
 * Distributed Valkey-backed sliding-window rate limiter protecting {@code POST /api/reports}.
 * Uses an atomic Lua script over a sorted set keyed by validated JWT subject UUID
 * ({@code <keyPrefix>:<userId>}). Fails closed with HTTP 503 if Valkey is unavailable.
 */
@Component
public class ReportRateLimiter {

	private static final Logger log = LoggerFactory.getLogger(ReportRateLimiter.class);
	private static final String DEFAULT_KEY_PREFIX = "circleup:report:rate";
	private static final String METRIC_RATE_LIMIT_CHECKS = "circleup.report.rate_limit.checks";

	private static final DefaultRedisScript<Long> SLIDING_WINDOW_SCRIPT = createScript();

	private final StringRedisTemplate redisTemplate;
	private final boolean enabled;
	private final int maxRequests;
	private final Duration window;
	private final String keyPrefix;
	private final Clock clock;
	private final MeterRegistry meterRegistry;

	@Autowired
	public ReportRateLimiter(
			StringRedisTemplate redisTemplate,
			@Value("${circleup.report.rate-limit.enabled:true}") boolean enabled,
			@Value("${circleup.report.rate-limit.max-requests:10}") int maxRequests,
			@Value("${circleup.report.rate-limit.window:1m}") Duration window,
			@Value("${circleup.report.rate-limit.key-prefix:" + DEFAULT_KEY_PREFIX + "}") String keyPrefix,
			ObjectProvider<MeterRegistry> meterRegistryProvider
	) {
		this(redisTemplate, enabled, maxRequests, window, keyPrefix, Clock.systemUTC(),
				meterRegistryProvider != null ? meterRegistryProvider.getIfAvailable() : null);
	}

	ReportRateLimiter(
			StringRedisTemplate redisTemplate,
			boolean enabled,
			int maxRequests,
			Duration window,
			String keyPrefix,
			Clock clock
	) {
		this(redisTemplate, enabled, maxRequests, window, keyPrefix, clock, null);
	}

	ReportRateLimiter(
			StringRedisTemplate redisTemplate,
			boolean enabled,
			int maxRequests,
			Duration window,
			String keyPrefix,
			Clock clock,
			MeterRegistry meterRegistry
	) {
		this.redisTemplate = redisTemplate;
		this.enabled = enabled;
		this.maxRequests = Math.max(1, maxRequests);
		this.window = (window == null || window.isZero() || window.isNegative()) ? Duration.ofMinutes(1) : window;
		this.keyPrefix = (keyPrefix == null || keyPrefix.isBlank()) ? DEFAULT_KEY_PREFIX : keyPrefix.trim();
		this.clock = clock;
		this.meterRegistry = meterRegistry;
	}

	public void checkAllowed(UUID reporterUserId) {
		if (!enabled || reporterUserId == null) {
			recordOutcome("disabled");
			return;
		}
		String key = keyPrefix + ":" + reporterUserId;
		long nowMs = clock.instant().toEpochMilli();
		long windowMs = window.toMillis();
		String member = nowMs + ":" + UUID.randomUUID();

		Long allowed;
		try {
			allowed = redisTemplate.execute(
					SLIDING_WINDOW_SCRIPT,
					List.of(key),
					String.valueOf(nowMs),
					String.valueOf(windowMs),
					String.valueOf(maxRequests),
					member
			);
		} catch (DataAccessException ex) {
			recordOutcome("unavailable");
			log.error("Valkey rate limiter unavailable (fail-closed, {})", ex.getClass().getSimpleName());
			throw new RateLimiterUnavailableException("Rate limiting service is temporarily unavailable. Please try again shortly.");
		}

		if (allowed == null) {
			recordOutcome("unavailable");
			log.error("Valkey rate limiter returned null result (fail-closed)");
			throw new RateLimiterUnavailableException("Rate limiting service is temporarily unavailable. Please try again shortly.");
		}
		if (allowed == 0L) {
			recordOutcome("rejected");
			log.warn("Report creation rejected by rate limiter (limit={}, windowMs={})", maxRequests, windowMs);
			throw new RateLimitExceededException("Too many report submissions. Please try again later.");
		}
		recordOutcome("allowed");
	}

	private void recordOutcome(String outcome) {
		if (meterRegistry != null) {
			meterRegistry.counter(METRIC_RATE_LIMIT_CHECKS, "outcome", outcome).increment();
		}
	}

	private static DefaultRedisScript<Long> createScript() {
		DefaultRedisScript<Long> script = new DefaultRedisScript<>();
		script.setResultType(Long.class);
		script.setScriptText("""
				local key = KEYS[1]
				local now = tonumber(ARGV[1])
				local window_ms = tonumber(ARGV[2])
				local limit = tonumber(ARGV[3])
				local member = ARGV[4]
				redis.call('ZREMRANGEBYSCORE', key, '-inf', now - window_ms)
				local count = redis.call('ZCARD', key)
				if count >= limit then
				  redis.call('PEXPIRE', key, window_ms)
				  return 0
				end
				redis.call('ZADD', key, now, member)
				redis.call('PEXPIRE', key, window_ms)
				return 1
				""");
		return script;
	}
}
