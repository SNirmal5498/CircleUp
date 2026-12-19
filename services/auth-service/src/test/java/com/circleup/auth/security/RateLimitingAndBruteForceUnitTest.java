package com.circleup.auth.security;

import com.circleup.auth.config.RateLimitProperties;
import com.circleup.auth.exception.RateLimitExceededException;
import com.circleup.auth.exception.RateLimitServiceUnavailableException;
import com.circleup.auth.testsupport.EmbeddedRedisHolder;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.mock.web.MockHttpServletRequest;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.when;

class RateLimitingAndBruteForceUnitTest {

	private static LettuceConnectionFactory connectionFactory;
	private static StringRedisTemplate redisTemplate;

	private MutableClock clock;
	private RateLimitProperties properties;

	@BeforeAll
	static void startRedisClient() {
		int port = EmbeddedRedisHolder.ensureStarted();
		RedisStandaloneConfiguration config = new RedisStandaloneConfiguration("127.0.0.1", port);
		connectionFactory = new LettuceConnectionFactory(config);
		connectionFactory.afterPropertiesSet();
		redisTemplate = new StringRedisTemplate(connectionFactory);
		redisTemplate.afterPropertiesSet();
	}

	@AfterAll
	static void stopRedisClient() {
		if (connectionFactory != null) {
			connectionFactory.destroy();
		}
	}

	@BeforeEach
	void setUp() {
		clock = new MutableClock(Instant.now());
		properties = new RateLimitProperties();
		properties.setKeyPrefix("circleup:unit:" + UUID.randomUUID());
		properties.getBruteForce().setMaxFailedAttempts(5);
		properties.getBruteForce().setFailureWindow(Duration.ofMinutes(5));
		properties.getBruteForce().setCooldown(Duration.ofMinutes(5));
	}

	@Test
	void slidingWindowAllowsWithinLimitRejectsExcessAndResetsAfterWindow() {
		RedisSlidingWindowRateLimiter limiter = new RedisSlidingWindowRateLimiter(redisTemplate, properties, clock);
		Duration window = Duration.ofMinutes(1);

		for (int i = 0; i < 5; i++) {
			assertTrue(limiter.tryAcquire("register", "10.0.0.1", 5, window).allowed());
		}

		RateLimiter.RateLimitDecision rejected = limiter.tryAcquire("register", "10.0.0.1", 5, window);
		assertFalse(rejected.allowed());
		assertTrue(rejected.retryAfterSeconds() >= 1L && rejected.retryAfterSeconds() <= 60L);

		// Different client IP stays unaffected
		assertTrue(limiter.tryAcquire("register", "10.0.0.2", 5, window).allowed());

		// Advance past 1-minute sliding window
		clock.advance(Duration.ofSeconds(61));
		assertTrue(limiter.tryAcquire("register", "10.0.0.1", 5, window).allowed());
	}

	@Test
	void slidingWindowHandlesConcurrentRequestsSafely() throws Exception {
		RedisSlidingWindowRateLimiter limiter = new RedisSlidingWindowRateLimiter(redisTemplate, properties, clock);
		Duration window = Duration.ofMinutes(1);
		int threads = 16;
		int maxRequests = 5;

		ExecutorService pool = Executors.newFixedThreadPool(threads);
		CountDownLatch ready = new CountDownLatch(threads);
		CountDownLatch start = new CountDownLatch(1);
		List<Callable<Boolean>> tasks = new ArrayList<>();

		for (int i = 0; i < threads; i++) {
			tasks.add(() -> {
				ready.countDown();
				start.await(5, TimeUnit.SECONDS);
				return limiter.tryAcquire("login", "192.168.1.10", maxRequests, window).allowed();
			});
		}

		List<Future<Boolean>> futures = new ArrayList<>();
		for (Callable<Boolean> task : tasks) {
			futures.add(pool.submit(task));
		}
		assertTrue(ready.await(5, TimeUnit.SECONDS));
		start.countDown();

		int allowedCount = 0;
		for (Future<Boolean> future : futures) {
			if (future.get(5, TimeUnit.SECONDS)) {
				allowedCount++;
			}
		}
		pool.shutdownNow();

		assertEquals(maxRequests, allowedCount);
	}

	@Test
	void loginAttemptServiceBlocksAfterThresholdHidesPiiAndRecoversAfterTtl() throws Exception {
		properties.getBruteForce().setCooldown(Duration.ofSeconds(1));
		RedisLoginAttemptService service = new RedisLoginAttemptService(redisTemplate, properties, clock);
		String ip = "10.0.0.5";
		String email = "member-secret@circleup.local";

		for (int i = 0; i < 4; i++) {
			service.recordFailure(ip, email);
			assertDoesNotThrow(() -> service.assertNotBlocked(ip, email));
		}

		// 5th failure activates Redis cooldown key with TTL
		service.recordFailure(ip, email);
		RateLimitExceededException ex = assertThrows(
				RateLimitExceededException.class,
				() -> service.assertNotBlocked(ip, email)
		);
		assertEquals(RedisLoginAttemptService.LOGIN_ATTEMPTS_EXCEEDED_CODE, ex.getErrorCode());
		assertTrue(ex.getRetryAfterSeconds() >= 1L);

		// Redis keys must never contain raw email or IP
		Set<String> keys = redisTemplate.keys(properties.getKeyPrefix() + ":*");
		assertNotNull(keys);
		assertFalse(keys.isEmpty());
		for (String key : keys) {
			assertFalse(key.contains(email));
			assertFalse(key.contains(ip));
		}

		// Other users on the same IP or same email on another IP are not blocked
		assertDoesNotThrow(() -> service.assertNotBlocked(ip, "other@circleup.local"));
		assertDoesNotThrow(() -> service.assertNotBlocked("10.0.0.99", email));

		// Wait for Redis TTL expiration (1s)
		Thread.sleep(1150L);
		assertDoesNotThrow(() -> service.assertNotBlocked(ip, email));
	}

	@Test
	void loginAttemptServiceResetsOnSuccessAndConcurrentFailures() throws Exception {
		RedisLoginAttemptService service = new RedisLoginAttemptService(redisTemplate, properties, clock);
		String ip = "10.0.0.8";
		String email = "reset@circleup.local";

		for (int i = 0; i < 4; i++) {
			service.recordFailure(ip, email);
		}
		service.recordSuccess(ip, email);

		for (int i = 0; i < 4; i++) {
			service.recordFailure(ip, email);
			assertDoesNotThrow(() -> service.assertNotBlocked(ip, email));
		}

		ExecutorService pool = Executors.newFixedThreadPool(4);
		CountDownLatch ready = new CountDownLatch(4);
		CountDownLatch start = new CountDownLatch(1);
		List<Future<?>> futures = new ArrayList<>();
		for (int i = 0; i < 4; i++) {
			futures.add(pool.submit(() -> {
				ready.countDown();
				start.await(5, TimeUnit.SECONDS);
				service.recordFailure(ip, "concurrent@circleup.local");
				service.recordFailure(ip, "concurrent@circleup.local");
				return null;
			}));
		}
		assertTrue(ready.await(5, TimeUnit.SECONDS));
		start.countDown();
		for (Future<?> future : futures) {
			future.get(5, TimeUnit.SECONDS);
		}
		pool.shutdownNow();

		assertThrows(RateLimitExceededException.class, () -> service.assertNotBlocked(ip, "concurrent@circleup.local"));
	}

	@Test
	void failurePolicyControlsRedisOutageBehavior() {
		StringRedisTemplate failingTemplate = Mockito.mock(StringRedisTemplate.class);
		when(failingTemplate.execute(any(), anyList(), any(), any(), any(), any()))
				.thenThrow(new RedisConnectionFailureException("Redis down"));
		when(failingTemplate.getExpire(any(), any())).thenThrow(new RedisConnectionFailureException("Redis down"));

		RateLimitProperties failClosedProps = new RateLimitProperties();
		failClosedProps.setFailurePolicy(RateLimitProperties.FailurePolicy.FAIL_CLOSED);

		RedisSlidingWindowRateLimiter closedLimiter = new RedisSlidingWindowRateLimiter(failingTemplate, failClosedProps);
		assertThrows(RateLimitServiceUnavailableException.class,
				() -> closedLimiter.tryAcquire("login", "10.0.0.1", 5, Duration.ofMinutes(1)));

		RedisLoginAttemptService closedAttempts = new RedisLoginAttemptService(failingTemplate, failClosedProps);
		assertThrows(RateLimitServiceUnavailableException.class,
				() -> closedAttempts.assertNotBlocked("10.0.0.1", "user@circleup.local"));

		RateLimitProperties failOpenProps = new RateLimitProperties();
		failOpenProps.setFailurePolicy(RateLimitProperties.FailurePolicy.FAIL_OPEN);

		RedisSlidingWindowRateLimiter openLimiter = new RedisSlidingWindowRateLimiter(failingTemplate, failOpenProps);
		assertTrue(openLimiter.tryAcquire("login", "10.0.0.1", 5, Duration.ofMinutes(1)).allowed());

		RedisLoginAttemptService openAttempts = new RedisLoginAttemptService(failingTemplate, failOpenProps);
		assertDoesNotThrow(() -> openAttempts.assertNotBlocked("10.0.0.1", "user@circleup.local"));
	}

	@Test
	void clientIpResolverRespectsTrustForwardedHeadersSetting() {
		MockHttpServletRequest request = new MockHttpServletRequest();
		request.setRemoteAddr("10.10.0.2");
		request.addHeader("X-Forwarded-For", "203.0.113.9, 10.10.0.2");

		RateLimitProperties untrusted = new RateLimitProperties();
		untrusted.setTrustForwardedHeaders(false);
		assertEquals("10.10.0.2", new ClientIpResolver(untrusted).resolve(request));

		RateLimitProperties trusted = new RateLimitProperties();
		trusted.setTrustForwardedHeaders(true);
		assertEquals("203.0.113.9", new ClientIpResolver(trusted).resolve(request));
	}

	private static final class MutableClock extends Clock {
		private final AtomicReference<Instant> current;

		private MutableClock(Instant initial) {
			this.current = new AtomicReference<>(initial);
		}

		void advance(Duration duration) {
			current.updateAndGet(instant -> instant.plus(duration));
		}

		@Override
		public ZoneId getZone() {
			return ZoneOffset.UTC;
		}

		@Override
		public Clock withZone(ZoneId zone) {
			return this;
		}

		@Override
		public Instant instant() {
			return current.get();
		}
	}
}
