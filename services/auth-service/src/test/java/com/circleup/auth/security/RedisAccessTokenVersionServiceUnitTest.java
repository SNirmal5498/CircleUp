package com.circleup.auth.security;

import com.circleup.auth.config.RefreshTokenProperties;
import com.circleup.auth.model.AuthUser;
import com.circleup.auth.model.PlatformRole;
import com.circleup.auth.repository.AuthUserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RedisAccessTokenVersionServiceUnitTest {

	@Mock
	private StringRedisTemplate redisTemplate;

	@Mock
	private ValueOperations<String, String> valueOps;

	@Mock
	private AuthUserRepository authUserRepository;

	@Test
	void failsClosedWhenRedisIsUnavailableDuringValidation() {
		UUID userId = UUID.randomUUID();
		when(redisTemplate.opsForValue()).thenReturn(valueOps);
		when(valueOps.get("circleup:auth:tv:" + userId))
				.thenThrow(new DataAccessResourceFailureException("Redis down"));

		RedisAccessTokenVersionService service =
				new RedisAccessTokenVersionService(redisTemplate, authUserRepository, new RefreshTokenProperties());

		AccessTokenVersionStore.ValidationStatus status = service.validateTokenVersion(userId, 0L);

		assertThat(status).isEqualTo(AccessTokenVersionStore.ValidationStatus.UNAVAILABLE);
		verifyNoInteractions(authUserRepository);
	}

	@Test
	void validatesMatchingAndMismatchedVersionsFromRedisWithoutDbLookup() {
		UUID userId = UUID.randomUUID();
		when(redisTemplate.opsForValue()).thenReturn(valueOps);
		when(valueOps.get("circleup:auth:tv:" + userId)).thenReturn("3");

		RedisAccessTokenVersionService service =
				new RedisAccessTokenVersionService(redisTemplate, authUserRepository, new RefreshTokenProperties());

		assertThat(service.validateTokenVersion(userId, 3L))
				.isEqualTo(AccessTokenVersionStore.ValidationStatus.VALID);
		assertThat(service.validateTokenVersion(userId, 2L))
				.isEqualTo(AccessTokenVersionStore.ValidationStatus.REVOKED);
		verifyNoInteractions(authUserRepository);
	}

	@Test
	void rejectsDisabledMarkerAndBackfillsOnColdCacheMiss() {
		UUID disabledId = UUID.randomUUID();
		UUID activeId = UUID.randomUUID();
		AuthUser activeUser = new AuthUser("active@circleup.test", "$2a$10$hash", PlatformRole.ROLE_USER);

		when(redisTemplate.opsForValue()).thenReturn(valueOps);
		when(valueOps.get("circleup:auth:tv:" + disabledId)).thenReturn("DISABLED");
		when(valueOps.get("circleup:auth:tv:" + activeId)).thenReturn(null);
		when(authUserRepository.findById(activeId)).thenReturn(Optional.of(activeUser));

		RedisAccessTokenVersionService service =
				new RedisAccessTokenVersionService(redisTemplate, authUserRepository, new RefreshTokenProperties());

		assertThat(service.validateTokenVersion(disabledId, 0L))
				.isEqualTo(AccessTokenVersionStore.ValidationStatus.REVOKED);
		assertThat(service.validateTokenVersion(activeId, 0L))
				.isEqualTo(AccessTokenVersionStore.ValidationStatus.VALID);
		assertThat(service.validateTokenVersion(activeId, 1L))
				.isEqualTo(AccessTokenVersionStore.ValidationStatus.REVOKED);
	}
}
