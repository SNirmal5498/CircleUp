package com.circleup.media.security;

import com.circleup.media.config.JwtProperties;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RedisAccessTokenVersionServiceTest {

	@Test
	void validatesMatchingVersionAndFailsClosedOnMismatchMissingDisabledCorruptOrOutage() {
		@SuppressWarnings("unchecked")
		ValueOperations<String, String> valueOps = mock(ValueOperations.class);
		StringRedisTemplate redis = mock(StringRedisTemplate.class);
		when(redis.opsForValue()).thenReturn(valueOps);

		JwtProperties props = new JwtProperties();
		props.setSecret("circleup-test-only-signing-secret-key-minimum-32-bytes");
		props.setIssuer("circleup-auth-service-test");

		UUID userId = UUID.randomUUID();
		String key = "circleup:auth:tv:" + userId;
		RedisAccessTokenVersionService service = new RedisAccessTokenVersionService(redis, props);

		when(valueOps.get(key)).thenReturn("5");
		assertThat(service.validateTokenVersion(userId, 5L))
				.isEqualTo(AccessTokenVersionStore.ValidationStatus.VALID);
		assertThat(service.validateTokenVersion(userId, 4L))
				.isEqualTo(AccessTokenVersionStore.ValidationStatus.REVOKED);

		when(valueOps.get(key)).thenReturn(null);
		assertThat(service.validateTokenVersion(userId, 5L))
				.isEqualTo(AccessTokenVersionStore.ValidationStatus.REVOKED);

		when(valueOps.get(key)).thenReturn("DISABLED");
		assertThat(service.validateTokenVersion(userId, 5L))
				.isEqualTo(AccessTokenVersionStore.ValidationStatus.REVOKED);

		when(valueOps.get(key)).thenReturn("not-a-number");
		assertThat(service.validateTokenVersion(userId, 5L))
				.isEqualTo(AccessTokenVersionStore.ValidationStatus.REVOKED);

		when(valueOps.get(key)).thenThrow(new DataAccessResourceFailureException("Redis down"));
		assertThat(service.validateTokenVersion(userId, 5L))
				.isEqualTo(AccessTokenVersionStore.ValidationStatus.UNAVAILABLE);
	}
}
