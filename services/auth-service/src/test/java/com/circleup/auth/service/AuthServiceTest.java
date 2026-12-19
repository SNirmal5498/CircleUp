package com.circleup.auth.service;

import com.circleup.auth.config.JwtProperties;
import com.circleup.auth.dto.AuthResponse;
import com.circleup.auth.dto.LoginRequest;
import com.circleup.auth.dto.RegisterRequest;
import com.circleup.auth.exception.AccountDisabledException;
import com.circleup.auth.exception.DuplicateEmailException;
import com.circleup.auth.exception.InvalidCredentialsException;
import com.circleup.auth.model.AuthUser;
import com.circleup.auth.model.PlatformRole;
import com.circleup.auth.repository.AuthUserRepository;
import com.circleup.auth.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

	@Mock
	private AuthUserRepository authUserRepository;

	@Mock
	private JwtService jwtService;

	private PasswordEncoder passwordEncoder;
	private JwtProperties jwtProperties;
	private AuthService authService;

	@BeforeEach
	void setUp() {
		passwordEncoder = new BCryptPasswordEncoder();
		jwtProperties = new JwtProperties();
		jwtProperties.setSecret("test-only-signing-secret-with-at-least-32-bytes");
		jwtProperties.setIssuer("circleup-auth-service-test");
		jwtProperties.setAccessTokenExpiration(Duration.ofMinutes(15));

		authService = new AuthService(authUserRepository, passwordEncoder, jwtService, jwtProperties);
	}

	@Test
	void registerNormalizesEmailHashesPasswordAssignsDefaultRoleAndGeneratesJwt() {
		UUID generatedId = UUID.randomUUID();
		when(authUserRepository.existsByEmailIgnoreCase("alice@circleup.local")).thenReturn(false);
		when(authUserRepository.saveAndFlush(any(AuthUser.class))).thenAnswer(invocation -> {
			AuthUser user = invocation.getArgument(0);
			ReflectionTestUtils.setField(user, "id", generatedId);
			return user;
		});
		when(jwtService.generateAccessToken(generatedId.toString(), List.of("ROLE_USER"), 0L))
				.thenReturn("generated-jwt-token");

		AuthResponse response = authService.register(
				new RegisterRequest("  Alice@CircleUp.LOCAL ", "StrongPass123!")
		);

		ArgumentCaptor<AuthUser> userCaptor = ArgumentCaptor.forClass(AuthUser.class);
		verify(authUserRepository).saveAndFlush(userCaptor.capture());
		AuthUser saved = userCaptor.getValue();

		assertEquals("alice@circleup.local", saved.getEmail());
		assertNotEquals("StrongPass123!", saved.getPasswordHash());
		assertTrue(passwordEncoder.matches("StrongPass123!", saved.getPasswordHash()));
		assertEquals(PlatformRole.ROLE_USER, saved.getRole());
		assertTrue(saved.isEnabled());

		assertEquals("generated-jwt-token", response.accessToken());
		assertEquals("Bearer", response.tokenType());
		assertEquals(900L, response.expiresInSeconds());
		assertNotNull(response.user());
		assertEquals(generatedId, response.user().id());
		assertEquals("alice@circleup.local", response.user().email());
		assertEquals(List.of("ROLE_USER"), response.user().roles());
	}

	@Test
	void registerRejectsDuplicateEmailBeforeSaving() {
		when(authUserRepository.existsByEmailIgnoreCase("alice@circleup.local")).thenReturn(true);

		assertThrows(
				DuplicateEmailException.class,
				() -> authService.register(new RegisterRequest("ALICE@circleup.local", "StrongPass123!"))
		);

		verify(authUserRepository, never()).saveAndFlush(any());
		verify(jwtService, never()).generateAccessToken(any(), any());
	}

	@Test
	void registerMapsConcurrentUniqueConstraintViolationToDuplicateEmailException() {
		when(authUserRepository.existsByEmailIgnoreCase("alice@circleup.local")).thenReturn(false);
		when(authUserRepository.saveAndFlush(any(AuthUser.class)))
				.thenThrow(new DataIntegrityViolationException("duplicate key"));

		assertThrows(
				DuplicateEmailException.class,
				() -> authService.register(new RegisterRequest("alice@circleup.local", "StrongPass123!"))
		);

		verify(jwtService, never()).generateAccessToken(any(), any());
	}

	@Test
	void loginSucceedsWithNormalizedEmailAndGeneratesJwt() {
		UUID userId = UUID.randomUUID();
		String hash = passwordEncoder.encode("StrongPass123!");
		AuthUser user = new AuthUser("member@circleup.local", hash, PlatformRole.ROLE_USER);
		ReflectionTestUtils.setField(user, "id", userId);

		when(authUserRepository.findByEmailIgnoreCase("member@circleup.local"))
				.thenReturn(Optional.of(user));
		when(jwtService.generateAccessToken(eq(userId.toString()), eq(List.of("ROLE_USER")), eq(0L)))
				.thenReturn("login-jwt-token");

		AuthResponse response = authService.login(
				new LoginRequest("  MEMBER@CircleUp.local ", "StrongPass123!")
		);

		assertEquals("login-jwt-token", response.accessToken());
		assertEquals("Bearer", response.tokenType());
		assertEquals(900L, response.expiresInSeconds());
		assertEquals(userId, response.user().id());
		assertEquals("member@circleup.local", response.user().email());
		assertEquals(List.of("ROLE_USER"), response.user().roles());
	}

	@Test
	void loginRejectsWrongPasswordAndUnknownEmailWithGenericInvalidCredentials() {
		String hash = passwordEncoder.encode("StrongPass123!");
		AuthUser user = new AuthUser("member@circleup.local", hash, PlatformRole.ROLE_USER);
		ReflectionTestUtils.setField(user, "id", UUID.randomUUID());

		when(authUserRepository.findByEmailIgnoreCase("member@circleup.local"))
				.thenReturn(Optional.of(user));
		when(authUserRepository.findByEmailIgnoreCase("unknown@circleup.local"))
				.thenReturn(Optional.empty());

		InvalidCredentialsException wrongPasswordEx = assertThrows(
				InvalidCredentialsException.class,
				() -> authService.login(new LoginRequest("member@circleup.local", "WrongPass999!"))
		);
		InvalidCredentialsException unknownEmailEx = assertThrows(
				InvalidCredentialsException.class,
				() -> authService.login(new LoginRequest("unknown@circleup.local", "StrongPass123!"))
		);

		assertEquals(wrongPasswordEx.getMessage(), unknownEmailEx.getMessage());
		verify(jwtService, never()).generateAccessToken(any(), any());
	}

	@Test
	void loginRejectsDisabledAccountWithValidCredentialsWithoutGeneratingJwt() {
		AuthUser disabledUser = new AuthUser(
				"disabled@circleup.local",
				passwordEncoder.encode("StrongPass123!"),
				PlatformRole.ROLE_USER
		);
		disabledUser.setEnabled(false);
		ReflectionTestUtils.setField(disabledUser, "id", UUID.randomUUID());

		when(authUserRepository.findByEmailIgnoreCase("disabled@circleup.local"))
				.thenReturn(Optional.of(disabledUser));

		assertThrows(
				AccountDisabledException.class,
				() -> authService.login(new LoginRequest("disabled@circleup.local", "StrongPass123!"))
		);
		assertThrows(
				InvalidCredentialsException.class,
				() -> authService.login(new LoginRequest("disabled@circleup.local", "WrongPass999!"))
		);

		verify(jwtService, never()).generateAccessToken(any(), any());
	}
}
