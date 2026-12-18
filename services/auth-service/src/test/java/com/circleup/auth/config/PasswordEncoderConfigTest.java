package com.circleup.auth.config;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@ActiveProfiles("test")
class PasswordEncoderConfigTest {

	@Autowired
	private PasswordEncoder passwordEncoder;

	@Test
	void passwordEncoderBeanIsBCryptPasswordEncoder() {
		assertInstanceOf(BCryptPasswordEncoder.class, passwordEncoder);
	}

	@Test
	void encodesAndMatchesPasswordWithoutStoringRawValue() {
		String rawPassword = "CircleUp-Test-Password-123";

		String encodedFirst = passwordEncoder.encode(rawPassword);
		String encodedSecond = passwordEncoder.encode(rawPassword);

		assertNotNull(encodedFirst);
		assertNotEquals(rawPassword, encodedFirst);
		assertNotEquals(encodedFirst, encodedSecond);
		assertTrue(passwordEncoder.matches(rawPassword, encodedFirst));
		assertTrue(passwordEncoder.matches(rawPassword, encodedSecond));
		assertFalse(passwordEncoder.matches("WrongPassword-123", encodedFirst));
	}
}
