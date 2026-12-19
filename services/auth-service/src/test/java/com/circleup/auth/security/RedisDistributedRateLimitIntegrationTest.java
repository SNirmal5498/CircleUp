package com.circleup.auth.security;

import com.circleup.auth.config.RateLimitProperties;
import com.circleup.auth.exception.RateLimitExceededException;
import com.circleup.auth.testsupport.EmbeddedRedisHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.Duration;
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

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies that independent Auth Service limiter instances share state atomically via Redis.
 */
class RedisDistributedRateLimitIntegrationTest {

	private LettuceConnectionFactory factoryNode1;
	private LettuceConnectionFactory factoryNode2;
	private StringRedisTemplate templateNode1;
	private StringRedisTemplate templateNode2;
	private RateLimitProperties properties;

	@BeforeEach
	void setUp() {
		int redisPort = EmbeddedRedisHolder.ensureStarted();
		RedisStandaloneConfiguration config = new RedisStandaloneConfiguration("127.0.0.1", redisPort);

		factoryNode1 = new LettuceConnectionFactory(config);
		factoryNode1.afterPropertiesSet();
		templateNode1 = new StringRedisTemplate(factoryNode1);
		templateNode1.afterPropertiesSet();

		factoryNode2 = new LettuceConnectionFactory(config);
		factoryNode2.afterPropertiesSet();
		templateNode2 = new StringRedisTemplate(factoryNode2);
		templateNode2.afterPropertiesSet();

		properties = new RateLimitProperties();
		properties.setKeyPrefix("circleup:test:dist:" + UUID.randomUUID());
		properties.getBruteForce().setMaxFailedAttempts(5);
		properties.getBruteForce().setFailureWindow(Duration.ofSeconds(10));
		properties.getBruteForce().setCooldown(Duration.ofSeconds(1));
	}

	@AfterEach
	void tearDown() {
		if (factoryNode1 != null) {
			factoryNode1.destroy();
		}
		if (factoryNode2 != null) {
			factoryNode2.destroy();
		}
	}

	@Test
	void multipleLimiterInstancesShareRateLimitCountersAndRecoverAfterTtl() throws Exception {
		RedisSlidingWindowRateLimiter node1 = new RedisSlidingWindowRateLimiter(templateNode1, properties);
		RedisSlidingWindowRateLimiter node2 = new RedisSlidingWindowRateLimiter(templateNode2, properties);
		Duration window = Duration.ofSeconds(1);
		String clientIp = "198.51.100.42";

		// 3 requests on node1 + 2 requests on node2 reach the shared limit of 5
		assertTrue(node1.tryAcquire("login", clientIp, 5, window).allowed());
		assertTrue(node1.tryAcquire("login", clientIp, 5, window).allowed());
		assertTrue(node1.tryAcquire("login", clientIp, 5, window).allowed());
		assertTrue(node2.tryAcquire("login", clientIp, 5, window).allowed());
		assertTrue(node2.tryAcquire("login", clientIp, 5, window).allowed());

		// Both nodes reject the 6th request because counters live in shared Redis
		RateLimiter.RateLimitDecision rejectedByNode1 = node1.tryAcquire("login", clientIp, 5, window);
		RateLimiter.RateLimitDecision rejectedByNode2 = node2.tryAcquire("login", clientIp, 5, window);
		assertFalse(rejectedByNode1.allowed());
		assertFalse(rejectedByNode2.allowed());
		assertTrue(rejectedByNode1.retryAfterSeconds() >= 1L);

		// Verify Redis keys have positive TTL and do not leak raw IP
		Set<String> keys = templateNode1.keys(properties.getKeyPrefix() + ":*");
		assertNotNull(keys);
		assertEquals(1, keys.size());
		String redisKey = keys.iterator().next();
		assertFalse(redisKey.contains(clientIp));
		Long ttlMs = templateNode1.getExpire(redisKey, TimeUnit.MILLISECONDS);
		assertNotNull(ttlMs);
		assertTrue(ttlMs > 0L);

		// Wait for Redis key expiration and verify both nodes recover
		Thread.sleep(1150L);
		assertTrue(node2.tryAcquire("login", clientIp, 5, window).allowed());
	}

	@Test
	void multipleAuthInstancesShareBruteForceCooldownAndSuccessReset() throws Exception {
		RedisLoginAttemptService node1 = new RedisLoginAttemptService(templateNode1, properties);
		RedisLoginAttemptService node2 = new RedisLoginAttemptService(templateNode2, properties);
		String clientIp = "198.51.100.77";
		String email = "distributed-victim@circleup.local";

		// 3 failures on node1 + 2 failures on node2 reach threshold of 5
		node1.recordFailure(clientIp, email);
		node1.recordFailure(clientIp, email);
		node1.recordFailure(clientIp, email);
		node2.recordFailure(clientIp, email);
		assertDoesNotThrow(() -> node1.assertNotBlocked(clientIp, email));
		node2.recordFailure(clientIp, email);

		// Both nodes enforce the shared cooldown
		assertThrows(RateLimitExceededException.class, () -> node1.assertNotBlocked(clientIp, email));
		assertThrows(RateLimitExceededException.class, () -> node2.assertNotBlocked(clientIp, email));

		// Keys must not contain raw email or IP and must expire via TTL
		Set<String> keys = templateNode1.keys(properties.getKeyPrefix() + ":*");
		assertNotNull(keys);
		assertFalse(keys.isEmpty());
		for (String key : keys) {
			assertFalse(key.contains(email));
			assertFalse(key.contains(clientIp));
		}

		// Wait for Redis cooldown TTL expiration
		Thread.sleep(1150L);
		assertDoesNotThrow(() -> node1.assertNotBlocked(clientIp, email));
		assertDoesNotThrow(() -> node2.assertNotBlocked(clientIp, email));

		// Failures on node1 are cleared when node2 records success
		node1.recordFailure(clientIp, email);
		node1.recordFailure(clientIp, email);
		node1.recordFailure(clientIp, email);
		node2.recordSuccess(clientIp, email);

		for (int i = 0; i < 4; i++) {
			node1.recordFailure(clientIp, email);
			assertDoesNotThrow(() -> node2.assertNotBlocked(clientIp, email));
		}
	}

	@Test
	void concurrentRequestsAcrossMultipleInstancesRespectAtomicRedisLimit() throws Exception {
		RedisSlidingWindowRateLimiter node1 = new RedisSlidingWindowRateLimiter(templateNode1, properties);
		RedisSlidingWindowRateLimiter node2 = new RedisSlidingWindowRateLimiter(templateNode2, properties);
		Duration window = Duration.ofSeconds(10);
		int threads = 20;
		int limit = 5;

		ExecutorService pool = Executors.newFixedThreadPool(threads);
		CountDownLatch ready = new CountDownLatch(threads);
		CountDownLatch start = new CountDownLatch(1);
		List<Callable<Boolean>> tasks = new ArrayList<>();

		for (int i = 0; i < threads; i++) {
			RedisSlidingWindowRateLimiter targetNode = (i % 2 == 0) ? node1 : node2;
			tasks.add(() -> {
				ready.countDown();
				start.await(5, TimeUnit.SECONDS);
				return targetNode.tryAcquire("register", "203.0.113.55", limit, window).allowed();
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

		assertEquals(limit, allowedCount);
	}
}
