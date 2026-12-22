package com.circleup.expense.security;

import com.circleup.expense.config.JwtProperties;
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

	private JwtProperties jwtProperties;
	private RedisAccessTokenVersionService service;

	@BeforeEach
	void setUp() {
		jwtProperties = new JwtProperties();
		jwtProperties.setSecret("test-only-jwt-signing-secret-key-at-least-32-bytes");
		service = new RedisAccessTokenVersionService(redisTemplate, jwtProperties);
	}

	@Test
	void validatesMatchingAndMismatchedVersionsUsingDefaultKeyPrefix() {
		UUID userId = UUID.randomUUID();
		when(redisTemplate.opsForValue()).thenReturn(valueOps);
		when(valueOps.get("circleup:auth:tv:" + userId)).thenReturn("3");

		assertThat(service.validateTokenVersion(userId, 3L))
				.isEqualTo(AccessTokenVersionStore.ValidationStatus.VALID);
		assertThat(service.validateTokenVersion(userId, 2L))
				.isEqualTo(AccessTokenVersionStore.ValidationStatus.REVOKED);
	}

	@Test
	void rejectsMissingDisabledOrCorruptCacheEntriesWithoutBypass() {
		UUID missingUser = UUID.randomUUID();
		UUID disabledUser = UUID.randomUUID();
		UUID corruptUser = UUID.randomUUID();
		when(redisTemplate.opsForValue()).thenReturn(valueOps);
		when(valueOps.get("circleup:auth:tv:" + missingUser)).thenReturn(null);
		when(valueOps.get("circleup:auth:tv:" + disabledUser)).thenReturn("DISABLED");
		when(valueOps.get("circleup:auth:tv:" + corruptUser)).thenReturn("not-a-number");

		assertThat(service.validateTokenVersion(missingUser, 0L))
				.isEqualTo(AccessTokenVersionStore.ValidationStatus.REVOKED);
		assertThat(service.validateTokenVersion(disabledUser, 0L))
				.isEqualTo(AccessTokenVersionStore.ValidationStatus.REVOKED);
		assertThat(service.validateTokenVersion(corruptUser, 0L))
				.isEqualTo(AccessTokenVersionStore.ValidationStatus.REVOKED);
	}

	@Test
	void returnsUnavailableWhenRedisThrowsDataAccessException() {
		UUID userId = UUID.randomUUID();
		when(redisTemplate.opsForValue()).thenReturn(valueOps);
		when(valueOps.get("circleup:auth:tv:" + userId))
				.thenThrow(new DataAccessResourceFailureException("Redis down"));

		assertThat(service.validateTokenVersion(userId, 0L))
				.isEqualTo(AccessTokenVersionStore.ValidationStatus.UNAVAILABLE);
	}
}
