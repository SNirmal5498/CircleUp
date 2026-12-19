package com.circleup.auth.service;

import com.circleup.auth.config.AdminBootstrapProperties;
import com.circleup.auth.model.AuthUser;
import com.circleup.auth.model.PlatformRole;
import com.circleup.auth.repository.AuthUserRepository;
import com.circleup.auth.service.AdminBootstrapService.BootstrapOutcome;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AdminBootstrapServiceTest {

	private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

	@Test
	void disabledByDefaultDoesNotQueryOrCreateUsers() {
		AdminBootstrapProperties props = new AdminBootstrapProperties();
		AuthUserRepository repo = mock(AuthUserRepository.class);
		AdminBootstrapService service = new AdminBootstrapService(props, repo, passwordEncoder);

		assertThat(service.bootstrapIfEnabled()).isEqualTo(BootstrapOutcome.DISABLED);
		verify(repo, never()).saveAndFlush(any());
	}

	@Test
	void enabledCreatesRoleAdminWithBcryptPassword() {
		AdminBootstrapProperties props = new AdminBootstrapProperties();
		props.setEnabled(true);
		props.setEmail("  Admin.Bootstrap@CircleUp.Test  ");
		props.setPassword("VeryStrongAdminPass!2026");

		AuthUserRepository repo = mock(AuthUserRepository.class);
		when(repo.findByEmailIgnoreCase("admin.bootstrap@circleup.test")).thenReturn(Optional.empty());
		when(repo.saveAndFlush(any(AuthUser.class))).thenAnswer(inv -> inv.getArgument(0));

		AdminBootstrapService service = new AdminBootstrapService(props, repo, passwordEncoder);
		assertThat(service.bootstrapIfEnabled()).isEqualTo(BootstrapOutcome.CREATED);

		verify(repo).saveAndFlush(org.mockito.ArgumentMatchers.argThat(user ->
				"admin.bootstrap@circleup.test".equals(user.getEmail())
						&& user.getRole() == PlatformRole.ROLE_ADMIN
						&& user.isEnabled()
						&& !"VeryStrongAdminPass!2026".equals(user.getPasswordHash())
						&& passwordEncoder.matches("VeryStrongAdminPass!2026", user.getPasswordHash())
		));
	}

	@Test
	void existingAdminIsIdempotentAndDoesNotOverwritePassword() {
		AdminBootstrapProperties props = new AdminBootstrapProperties();
		props.setEnabled(true);
		props.setEmail("admin@circleup.test");
		props.setPassword("NewPasswordAttempt!2026");

		AuthUser existingAdmin = new AuthUser("admin@circleup.test", "$2a$10$existingHash", PlatformRole.ROLE_ADMIN);
		AuthUserRepository repo = mock(AuthUserRepository.class);
		when(repo.findByEmailIgnoreCase("admin@circleup.test")).thenReturn(Optional.of(existingAdmin));

		AdminBootstrapService service = new AdminBootstrapService(props, repo, passwordEncoder);
		assertThat(service.bootstrapIfEnabled()).isEqualTo(BootstrapOutcome.ALREADY_EXISTS);
		verify(repo, never()).saveAndFlush(any());
		assertThat(existingAdmin.getPasswordHash()).isEqualTo("$2a$10$existingHash");
	}

	@Test
	void existingRoleUserIsNeverAutoPromoted() {
		AdminBootstrapProperties props = new AdminBootstrapProperties();
		props.setEnabled(true);
		props.setEmail("member@circleup.test");
		props.setPassword("VeryStrongAdminPass!2026");

		AuthUser member = new AuthUser("member@circleup.test", "$2a$10$memberHash", PlatformRole.ROLE_USER);
		AuthUserRepository repo = mock(AuthUserRepository.class);
		when(repo.findByEmailIgnoreCase("member@circleup.test")).thenReturn(Optional.of(member));

		AdminBootstrapService service = new AdminBootstrapService(props, repo, passwordEncoder);
		assertThat(service.bootstrapIfEnabled()).isEqualTo(BootstrapOutcome.CONFLICT_NON_ADMIN);
		verify(repo, never()).saveAndFlush(any());
		assertThat(member.getRole()).isEqualTo(PlatformRole.ROLE_USER);
	}

	@Test
	void concurrentDuplicateInsertIsHandledIdempotently() {
		AdminBootstrapProperties props = new AdminBootstrapProperties();
		props.setEnabled(true);
		props.setEmail("race@circleup.test");
		props.setPassword("VeryStrongAdminPass!2026");

		AuthUserRepository repo = mock(AuthUserRepository.class);
		when(repo.findByEmailIgnoreCase("race@circleup.test")).thenReturn(Optional.empty());
		when(repo.saveAndFlush(any(AuthUser.class))).thenThrow(new DataIntegrityViolationException("duplicate"));

		AdminBootstrapService service = new AdminBootstrapService(props, repo, passwordEncoder);
		assertThat(service.bootstrapIfEnabled()).isEqualTo(BootstrapOutcome.ALREADY_EXISTS);
	}

	@Test
	void invalidConfigurationFailsFastWithoutLeakingSecrets() {
		AuthUserRepository repo = mock(AuthUserRepository.class);

		AdminBootstrapProperties shortPass = new AdminBootstrapProperties();
		shortPass.setEnabled(true);
		shortPass.setEmail("admin@circleup.test");
		shortPass.setPassword("Short!12");
		assertThatThrownBy(() -> new AdminBootstrapService(shortPass, repo, passwordEncoder).bootstrapIfEnabled())
				.isInstanceOf(IllegalStateException.class)
				.hasMessageNotContaining("Short!12")
				.hasMessageNotContaining("admin@circleup.test");

		AdminBootstrapProperties badEmail = new AdminBootstrapProperties();
		badEmail.setEnabled(true);
		badEmail.setEmail("not-an-email");
		badEmail.setPassword("VeryStrongAdminPass!2026");
		assertThatThrownBy(() -> new AdminBootstrapService(badEmail, repo, passwordEncoder).bootstrapIfEnabled())
				.isInstanceOf(IllegalStateException.class)
				.hasMessageNotContaining("not-an-email")
				.hasMessageNotContaining("VeryStrongAdminPass!2026");

		AdminBootstrapProperties longUtf8Pass = new AdminBootstrapProperties();
		longUtf8Pass.setEnabled(true);
		longUtf8Pass.setEmail("admin@circleup.test");
		longUtf8Pass.setPassword("é".repeat(37)); // 74 UTF-8 bytes
		assertThatThrownBy(() -> new AdminBootstrapService(longUtf8Pass, repo, passwordEncoder).bootstrapIfEnabled())
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("72 UTF-8 bytes");
	}
}
