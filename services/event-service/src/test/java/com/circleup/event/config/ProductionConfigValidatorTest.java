package com.circleup.event.config;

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
				.withProperty("spring.data.redis.host", "circleup-redis")
				.withProperty("spring.data.redis.ssl.enabled", "false");

		ProductionConfigValidator localGroup = new ProductionConfigValidator(jwt, group, env);
		assertThrows(IllegalStateException.class, localGroup::validate);

		group.setBaseUrl("http://circleup-group:8083");
		MockEnvironment localRedisEnv = new MockEnvironment()
				.withProperty("spring.data.redis.host", "127.0.0.1")
				.withProperty("spring.data.redis.ssl.enabled", "false");
		ProductionConfigValidator localRedis = new ProductionConfigValidator(jwt, group, localRedisEnv);
		assertThrows(IllegalStateException.class, localRedis::validate);
	}

	@Test
	void acceptsExplicitNonLoopbackProdConfiguration() {
		JwtProperties jwt = validJwt();
		GroupServiceProperties group = new GroupServiceProperties();
		group.setBaseUrl("http://circleup-group:8083");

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
