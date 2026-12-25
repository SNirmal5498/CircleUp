package com.circleup.notification.security;

import com.circleup.notification.config.JwtProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ValkeyAndJwtSecurityTest {

	private StringRedisTemplate redisTemplate;
	private ValueOperations<String, String> valueOps;
	private ValkeyAccessTokenVersionService service;

	@BeforeEach
	@SuppressWarnings("unchecked")
	void setUp() {
		redisTemplate = mock(StringRedisTemplate.class);
		valueOps = mock(ValueOperations.class);
		when(redisTemplate.opsForValue()).thenReturn(valueOps);
		JwtProperties props = new JwtProperties();
		props.setSecret("test-only-notification-jwt-signing-secret-32-bytes");
		props.setIssuer("circleup-auth-service-test");
		service = new ValkeyAccessTokenVersionService(redisTemplate, props);
	}

	@Test
	void returnsValidOnlyWhenVersionMatches() {
		UUID userId = UUID.randomUUID();
		String key = "circleup:auth:tv:" + userId;
		when(valueOps.get(key)).thenReturn("3");

		assertThat(service.validateTokenVersion(userId, 3L)).isEqualTo(AccessTokenVersionStore.ValidationStatus.VALID);
		assertThat(service.validateTokenVersion(userId, 2L)).isEqualTo(AccessTokenVersionStore.ValidationStatus.REVOKED);
	}

	@Test
	void failsClosedForMissingDisabledCorruptAndUnavailableValkey() {
		UUID userId = UUID.randomUUID();
		String key = "circleup:auth:tv:" + userId;

		when(valueOps.get(key)).thenReturn(null);
		assertThat(service.validateTokenVersion(userId, 1L)).isEqualTo(AccessTokenVersionStore.ValidationStatus.REVOKED);

		when(valueOps.get(key)).thenReturn("DISABLED");
		assertThat(service.validateTokenVersion(userId, 1L)).isEqualTo(AccessTokenVersionStore.ValidationStatus.REVOKED);

		when(valueOps.get(key)).thenReturn("corrupt-value");
		assertThat(service.validateTokenVersion(userId, 1L)).isEqualTo(AccessTokenVersionStore.ValidationStatus.REVOKED);

		when(valueOps.get(key)).thenThrow(new DataAccessResourceFailureException("Valkey down"));
		assertThat(service.validateTokenVersion(userId, 1L)).isEqualTo(AccessTokenVersionStore.ValidationStatus.UNAVAILABLE);
	}
}
