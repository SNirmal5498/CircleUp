package com.circleup.media.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class JwtPropertiesTest {

	private static final String TEST_VALID_SECRET = "test-only-signing-secret-with-at-least-32-bytes";

	@Test
	void validateAcceptsStrongSecretAndValidIssuer() {
		JwtProperties properties = new JwtProperties();
		properties.setSecret(TEST_VALID_SECRET);
		properties.setIssuer("circleup-auth-service-test");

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
}
