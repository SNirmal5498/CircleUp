package com.circleup.expense.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class JwtPropertiesTest {

	@Test
	void rejectsBlankOrShortSecret() {
		JwtProperties blank = new JwtProperties();
		blank.setSecret("   ");
		assertThrows(IllegalStateException.class, blank::validate);

		JwtProperties tooShort = new JwtProperties();
		tooShort.setSecret("short-31-byte-secret-key-123456");
		assertThrows(IllegalStateException.class, tooShort::validate);
	}

	@Test
	void rejectsBlankIssuerOrRevocationPrefix() {
		JwtProperties blankIssuer = new JwtProperties();
		blankIssuer.setSecret("valid-32-byte-secret-key-12345678");
		blankIssuer.setIssuer("  ");
		assertThrows(IllegalStateException.class, blankIssuer::validate);

		JwtProperties blankPrefix = new JwtProperties();
		blankPrefix.setSecret("valid-32-byte-secret-key-12345678");
		blankPrefix.getRevocation().setKeyPrefix(" ");
		assertThrows(IllegalStateException.class, blankPrefix::validate);
	}

	@Test
	void acceptsValidSecretAndDefaults() {
		JwtProperties valid = new JwtProperties();
		valid.setSecret("valid-32-byte-secret-key-12345678");

		assertDoesNotThrow(valid::validate);
		assertEquals("circleup-auth-service", valid.getIssuer());
		assertEquals("circleup:auth", valid.getRevocation().getKeyPrefix());
	}
}
