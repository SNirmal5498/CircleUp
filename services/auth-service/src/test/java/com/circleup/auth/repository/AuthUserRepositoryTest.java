package com.circleup.auth.repository;

import com.circleup.auth.model.AuthUser;
import com.circleup.auth.model.PlatformRole;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.test.context.ActiveProfiles;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
class AuthUserRepositoryTest {

	@Autowired
	private AuthUserRepository authUserRepository;

	@Test
	void savesUserWithGeneratedUuidAndFindsCaseInsensitively() {
		AuthUser saved = authUserRepository.saveAndFlush(
				new AuthUser("member@circleup.local", "$2a$10$hashedPasswordExample", PlatformRole.ROLE_USER)
		);

		assertNotNull(saved.getId());
		assertNotNull(saved.getCreatedAt());
		assertNotNull(saved.getUpdatedAt());
		assertTrue(saved.isEnabled());
		assertEquals(PlatformRole.ROLE_USER, saved.getRole());

		assertTrue(authUserRepository.existsByEmailIgnoreCase("MEMBER@CIRCLEUP.LOCAL"));
		assertFalse(authUserRepository.existsByEmailIgnoreCase("missing@circleup.local"));

		Optional<AuthUser> found = authUserRepository.findByEmailIgnoreCase("Member@CircleUp.Local");
		assertTrue(found.isPresent());
		assertEquals(saved.getId(), found.get().getId());
	}
}
