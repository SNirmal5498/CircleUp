package com.circleup.auth.dto;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AuthDtoValidationTest {

	private static ValidatorFactory validatorFactory;
	private static Validator validator;

	@BeforeAll
	static void setUpValidator() {
		validatorFactory = Validation.buildDefaultValidatorFactory();
		validator = validatorFactory.getValidator();
	}

	@AfterAll
	static void tearDownValidator() {
		validatorFactory.close();
	}

	@Test
	void registerRequestPassesWithValidEmailAndPassword() {
		RegisterRequest request = new RegisterRequest("member@circleup.local", "StrongPass123!");

		Set<ConstraintViolation<RegisterRequest>> violations = validator.validate(request);

		assertTrue(violations.isEmpty());
	}

	@Test
	void registerRequestRejectsInvalidEmailAndOutOfRangePassword() {
		String overLimitEmail = "a".repeat(245) + "@example.com";
		RegisterRequest invalid = new RegisterRequest("not-an-email", "short");
		RegisterRequest blankAndTooLong = new RegisterRequest(" ", "x".repeat(73));
		RegisterRequest tooLongEmail = new RegisterRequest(overLimitEmail, "ValidPass123");

		assertFalse(validator.validate(invalid).isEmpty());
		assertEquals(2, validator.validate(invalid).size());
		assertFalse(validator.validate(blankAndTooLong).isEmpty());
		assertFalse(validator.validate(tooLongEmail).isEmpty());
	}

	@Test
	void loginRequestPassesWithValidCredentialsAndRejectsInvalidInput() {
		LoginRequest valid = new LoginRequest("member@circleup.local", "pass");
		assertTrue(validator.validate(valid).isEmpty());

		LoginRequest invalid = new LoginRequest("bad-email", "");
		Set<ConstraintViolation<LoginRequest>> violations = validator.validate(invalid);
		assertEquals(2, violations.size());

		LoginRequest tooLongPassword = new LoginRequest("member@circleup.local", "x".repeat(73));
		assertFalse(validator.validate(tooLongPassword).isEmpty());
	}

	@Test
	void registerAndLoginRejectMultiBytePasswordsExceeding72Utf8Bytes() {
		// 40 x 'é' = 40 chars (<= 72) but 80 UTF-8 bytes (> 72 BCrypt limit)
		String multiByteOver72Bytes = "é".repeat(40);
		RegisterRequest registerRequest = new RegisterRequest("member@circleup.local", multiByteOver72Bytes);
		LoginRequest loginRequest = new LoginRequest("member@circleup.local", multiByteOver72Bytes);

		Set<ConstraintViolation<RegisterRequest>> regViolations = validator.validate(registerRequest);
		Set<ConstraintViolation<LoginRequest>> loginViolations = validator.validate(loginRequest);

		assertEquals(1, regViolations.size());
		assertEquals("password", regViolations.iterator().next().getPropertyPath().toString());
		assertEquals(1, loginViolations.size());
		assertEquals("password", loginViolations.iterator().next().getPropertyPath().toString());
	}

	@Test
	void authResponseAndApiErrorResponsePreserveAdrStructure() {
		UUID userId = UUID.randomUUID();
		AuthResponse.UserSummary summary = new AuthResponse.UserSummary(
				userId,
				"member@circleup.local",
				List.of("ROLE_USER")
		);
		AuthResponse response = AuthResponse.bearer("jwt-token", 900L, summary);

		assertEquals("Bearer", response.tokenType());
		assertEquals(900L, response.expiresInSeconds());
		assertEquals(userId, response.user().id());
		assertEquals(List.of("ROLE_USER"), response.user().roles());

		ApiErrorResponse error = new ApiErrorResponse(
				Instant.parse("2026-12-17T08:00:00Z"),
				400,
				"Bad Request",
				"VALIDATION_ERROR",
				"Request validation failed.",
				"/api/auth/register",
				null
		);

		assertEquals(400, error.status());
		assertEquals("VALIDATION_ERROR", error.code());
		assertTrue(error.details().isEmpty());
	}
}
