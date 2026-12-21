package com.circleup.expense.config;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ProductionConfigValidatorTest {

	@Test
	void rejectsLocalhostRedisOrGroupServiceInProd() {
		JwtProperties jwt = validJwt();
		GroupServiceProperties group = new GroupServiceProperties();
		group.setBaseUrl("http://localhost:8083");

		MockEnvironment env = new MockEnvironment()
				.withProperty("spring.data.redis.host", "redis-internal")
				.withProperty("spring.data.redis.ssl.enabled", "true");

		ProductionConfigValidator validatorLocalGroup = new ProductionConfigValidator(jwt, group, env);
		assertThrows(IllegalStateException.class, validatorLocalGroup::validate);

		group.setBaseUrl("http://group-service:8083");
		MockEnvironment localhostRedis = new MockEnvironment()
				.withProperty("spring.data.redis.host", "localhost")
				.withProperty("spring.data.redis.ssl.enabled", "true");
		ProductionConfigValidator validatorLocalRedis = new ProductionConfigValidator(jwt, group, localhostRedis);
		assertThrows(IllegalStateException.class, validatorLocalRedis::validate);
	}

	@Test
	void acceptsExplicitNonLoopbackProdConfiguration() {
		JwtProperties jwt = validJwt();
		GroupServiceProperties group = new GroupServiceProperties();
		group.setBaseUrl("http://group-service:8083");

		MockEnvironment env = new MockEnvironment()
				.withProperty("spring.data.redis.host", "circleup-redis")
				.withProperty("spring.data.redis.ssl.enabled", "false");

		ProductionConfigValidator validator = new ProductionConfigValidator(jwt, group, env);
		assertDoesNotThrow(validator::validate);
	}

	private JwtProperties validJwt() {
		JwtProperties jwt = new JwtProperties();
		jwt.setSecret("prod-only-test-jwt-secret-at-least-32-bytes-long");
		return jwt;
	}
}
