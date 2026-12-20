package com.circleup.auth.service;

import com.circleup.auth.exception.AdminOperationNotAllowedException;
import com.circleup.auth.model.AuthUser;
import com.circleup.auth.model.PlatformRole;
import com.circleup.auth.repository.AuthUserRepository;
import com.circleup.auth.security.RefreshTokenStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.lang.reflect.Field;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminUserServiceUnitTest {

	@Mock
	private AuthUserRepository authUserRepository;

	@Mock
	private RefreshTokenStore refreshTokenStore;

	@Test
	void preventsDisablingOrDemotingLastActiveAdminEvenByDifferentActorId() throws Exception {
		UUID actingAdminId = UUID.randomUUID();
		UUID lastAdminId = UUID.randomUUID();

		AuthUser lastAdmin = new AuthUser("sole.admin@circleup.test", "$2a$10$hash", PlatformRole.ROLE_ADMIN);
		setField(lastAdmin, "id", lastAdminId);

		when(authUserRepository.findActiveByRoleForUpdate(PlatformRole.ROLE_ADMIN))
				.thenReturn(java.util.List.of(lastAdmin));
		when(authUserRepository.findById(lastAdminId)).thenReturn(Optional.of(lastAdmin));

		AdminUserService service = new AdminUserService(authUserRepository, refreshTokenStore);

		assertThatThrownBy(() -> service.updateUserStatus(actingAdminId, lastAdminId, false))
				.isInstanceOf(AdminOperationNotAllowedException.class)
				.hasMessageContaining("last active administrator");

		assertThatThrownBy(() -> service.updateUserRole(actingAdminId, lastAdminId, "ROLE_USER"))
				.isInstanceOf(AdminOperationNotAllowedException.class)
				.hasMessageContaining("last active administrator");
	}

	@Test
	void disablingUserRevokesAllRefreshTokenFamilies() throws Exception {
		UUID actingAdminId = UUID.randomUUID();
		UUID targetId = UUID.randomUUID();

		AuthUser target = new AuthUser("member@circleup.test", "$2a$10$hash", PlatformRole.ROLE_USER);
		setField(target, "id", targetId);

		when(authUserRepository.findById(targetId)).thenReturn(Optional.of(target));
		when(authUserRepository.saveAndFlush(target)).thenReturn(target);

		AdminUserService service = new AdminUserService(authUserRepository, refreshTokenStore);
		service.updateUserStatus(actingAdminId, targetId, false);

		verify(refreshTokenStore).revokeAllForUser(targetId);
	}

	private static void setField(Object target, String name, Object value) throws Exception {
		Field field = target.getClass().getDeclaredField(name);
		field.setAccessible(true);
		field.set(target, value);
	}
}
