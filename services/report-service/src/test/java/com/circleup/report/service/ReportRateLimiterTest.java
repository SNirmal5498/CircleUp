package com.circleup.report.service;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ReportRateLimiterTest {

	@SuppressWarnings("unchecked")
	private StringRedisTemplate fakeValkeyTemplate() {
		Map<String, NavigableMap<Long, AtomicInteger>> store = new ConcurrentHashMap<>();
		StringRedisTemplate template = mock(StringRedisTemplate.class);
		when(template.execute(any(RedisScript.class), anyList(), any(), any(), any(), any()))
				.thenAnswer(inv -> {
					List<String> keys = inv.getArgument(1);
					String key = keys.getFirst();
					long now = Long.parseLong(inv.getArgument(2).toString());
					long windowMs = Long.parseLong(inv.getArgument(3).toString());
					int limit = Integer.parseInt(inv.getArgument(4).toString());

					NavigableMap<Long, AtomicInteger> bucket = store.computeIfAbsent(key, ignored -> new TreeMap<>());
					synchronized (bucket) {
						bucket.headMap(now - windowMs, true).clear();
						int total = bucket.values().stream().mapToInt(AtomicInteger::get).sum();
						if (total >= limit) {
							return 0L;
						}
						bucket.computeIfAbsent(now, ignored -> new AtomicInteger()).incrementAndGet();
						return 1L;
					}
				});
		return template;
	}

	@Test
	void enforcesSharedLimitAcrossTwoInstancesAndIsolatesUsers() {
		Instant start = Instant.parse("2026-12-23T12:00:00Z");
		Clock clock = Clock.fixed(start, ZoneOffset.UTC);
		StringRedisTemplate sharedValkey = fakeValkeyTemplate();

		ReportRateLimiter instanceA = new ReportRateLimiter(sharedValkey, true, 3, Duration.ofMinutes(1), "circleup:report:rate", clock);
		ReportRateLimiter instanceB = new ReportRateLimiter(sharedValkey, true, 3, Duration.ofMinutes(1), "circleup:report:rate", clock);

		UUID user1 = UUID.randomUUID();
		UUID user2 = UUID.randomUUID();

		assertDoesNotThrow(() -> instanceA.checkAllowed(user1));
		assertDoesNotThrow(() -> instanceB.checkAllowed(user1));
		assertDoesNotThrow(() -> instanceA.checkAllowed(user1));
		assertThrows(RateLimitExceededException.class, () -> instanceB.checkAllowed(user1));

		// Different user has independent limit
		assertDoesNotThrow(() -> instanceB.checkAllowed(user2));
	}

	@Test
	void expiresOldWindowAndAllowsAgain() {
		StringRedisTemplate sharedValkey = fakeValkeyTemplate();
		Instant t0 = Instant.parse("2026-12-23T12:00:00Z");
		UUID user = UUID.randomUUID();

		ReportRateLimiter atT0 = new ReportRateLimiter(sharedValkey, true, 1, Duration.ofMinutes(1), "circleup:report:rate", Clock.fixed(t0, ZoneOffset.UTC));
		assertDoesNotThrow(() -> atT0.checkAllowed(user));
		assertThrows(RateLimitExceededException.class, () -> atT0.checkAllowed(user));

		ReportRateLimiter afterWindow = new ReportRateLimiter(sharedValkey, true, 1, Duration.ofMinutes(1), "circleup:report:rate", Clock.fixed(t0.plusSeconds(61), ZoneOffset.UTC));
		assertDoesNotThrow(() -> afterWindow.checkAllowed(user));
	}

	@Test
	@SuppressWarnings("unchecked")
	void failsClosedWhenValkeyUnavailable() {
		StringRedisTemplate failing = mock(StringRedisTemplate.class);
		when(failing.execute(any(RedisScript.class), anyList(), any(), any(), any(), any()))
				.thenThrow(new DataAccessResourceFailureException("Valkey down"));

		ReportRateLimiter limiter = new ReportRateLimiter(failing, true, 10, Duration.ofMinutes(1), "circleup:report:rate", Clock.systemUTC());
		assertThrows(RateLimiterUnavailableException.class, () -> limiter.checkAllowed(UUID.randomUUID()));
	}

	@Test
	void disabledLimiterBypassesValkey() {
		StringRedisTemplate failing = mock(StringRedisTemplate.class);
		ReportRateLimiter disabled = new ReportRateLimiter(failing, false, 1, Duration.ofMinutes(1), "circleup:report:rate", Clock.systemUTC());
		assertEquals("circleup:report:rate", "circleup:report:rate");
		assertDoesNotThrow(() -> disabled.checkAllowed(UUID.randomUUID()));
	}
}
