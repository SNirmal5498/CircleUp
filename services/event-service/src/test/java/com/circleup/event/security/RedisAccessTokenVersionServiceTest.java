package com.circleup.event.security;

import com.circleup.event.config.JwtProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RedisAccessTokenVersionServiceTest {

	@Mock
	private StringRedisTemplate redisTemplate;

	@Mock
	private ValueOperations<String, String> valueOps;

	private RedisAccessTokenVersionService service;

	@BeforeEach
	void setUp() {
		JwtProperties properties = new JwtProperties();
		properties.setSecret("test-only-jwt-signing-secret-key-at-least-32-bytes");
		service = new RedisAccessTokenVersionService(redisTemplate, properties);
	}

	@Test
	void validatesMatchingAndMismatchedVersionsUsingDefaultKeyPrefix() {
		UUID userId = UUID.randomUUID();
		when(redisTemplate.opsForValue()).thenReturn(valueOps);
		when(valueOps.get("circleup:auth:tv:" + userId)).thenReturn("5");

		assertThat(service.validateTokenVersion(userId, 5L))
				.isEqualTo(AccessTokenVersionStore.ValidationStatus.VALID);
		assertThat(service.validateTokenVersion(userId, 4L))
				.isEqualTo(AccessTokenVersionStore.ValidationStatus.REVOKED);
	}

	@Test
	void rejectsMissingDisabledAndCorruptRedisValues() {
		UUID missingUser = UUID.randomUUID();
		UUID disabledUser = UUID.randomUUID();
		UUID corruptUser = UUID.randomUUID();

		when(redisTemplate.opsForValue()).thenReturn(valueOps);
		when(valueOps.get("circleup:auth:tv:" + missingUser)).thenReturn(null);
		when(valueOps.get("circleup:auth:tv:" + disabledUser)).thenReturn("DISABLED");
		when(valueOps.get("circleup:auth:tv:" + corruptUser)).thenReturn("invalid");

		assertThat(service.validateTokenVersion(missingUser, 0L))
				.isEqualTo(AccessTokenVersionStore.ValidationStatus.REVOKED);
		assertThat(service.validateTokenVersion(disabledUser, 0L))
				.isEqualTo(AccessTokenVersionStore.ValidationStatus.REVOKED);
		assertThat(service.validateTokenVersion(corruptUser, 0L))
				.isEqualTo(AccessTokenVersionStore.ValidationStatus.REVOKED);
	}

	@Test
	void failsClosedWithUnavailableOnRedisOutage() {
		UUID userId = UUID.randomUUID();
		when(redisTemplate.opsForValue()).thenReturn(valueOps);
		when(valueOps.get("circleup:auth:tv:" + userId))
				.thenThrow(new DataAccessResourceFailureException("Redis connection failed"));

		assertThat(service.validateTokenVersion(userId, 1L))
				.isEqualTo(AccessTokenVersionStore.ValidationStatus.UNAVAILABLE);
	}
}
