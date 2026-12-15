package com.circleup.auth.config;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class JwtPropertiesTest {

	private static final String TEST_VALID_SECRET = "test-only-signing-secret-with-at-least-32-bytes";

	@Test
	void validateAcceptsStrongSecretAndPositiveExpiration() {
		JwtProperties properties = new JwtProperties();
		properties.setSecret(TEST_VALID_SECRET);
		properties.setIssuer("circleup-auth-service-test");
		properties.setAccessTokenExpiration(Duration.ofMinutes(15));

		assertDoesNotThrow(properties::validate);
	}

	@Test
	void validateRejectsBlankSecret() {
		JwtProperties properties = new JwtProperties();
		properties.setSecret("   ");

		assertThrows(IllegalStateException.class, properties::validate);
	}

	@Test
	void validateRejectsWeakShortSecret() {
		JwtProperties properties = new JwtProperties();
		properties.setSecret("too-short-secret");

		assertThrows(IllegalStateException.class, properties::validate);
	}

	@Test
	void validateRejectsBlankIssuer() {
		JwtProperties properties = new JwtProperties();
		properties.setSecret(TEST_VALID_SECRET);
		properties.setIssuer(" ");

		assertThrows(IllegalStateException.class, properties::validate);
	}

	@Test
	void validateRejectsNonPositiveExpiration() {
		JwtProperties properties = new JwtProperties();
		properties.setSecret(TEST_VALID_SECRET);
		properties.setAccessTokenExpiration(Duration.ZERO);

		assertThrows(IllegalStateException.class, properties::validate);

		properties.setAccessTokenExpiration(Duration.ofMinutes(-5));
		assertThrows(IllegalStateException.class, properties::validate);
	}
}
