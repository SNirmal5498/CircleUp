package com.circleup.media.security;

import com.circleup.media.config.JwtProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.IncorrectClaimException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.MalformedJwtException;
import io.jsonwebtoken.security.Keys;
import io.jsonwebtoken.security.SignatureException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JwtValidationServiceTest {

	private static final String TEST_SECRET = "test-only-jwt-signing-secret-key-at-least-32-bytes";
	private static final String OTHER_SECRET = "different-test-only-signing-secret-key-32-bytes";
	private static final String TEST_ISSUER = "circleup-auth-service-test";
	private static final Instant FIXED_NOW = Instant.parse("2026-12-17T10:00:00Z");
	private static final String USER_UUID = "550e8400-e29b-41d4-a716-446655440000";

	private JwtProperties properties;
	private JwtValidationService jwtValidationService;

	@BeforeEach
	void setUp() {
		properties = new JwtProperties();
		properties.setSecret(TEST_SECRET);
		properties.setIssuer(TEST_ISSUER);

		jwtValidationService = new JwtValidationService(properties, Clock.fixed(FIXED_NOW, ZoneOffset.UTC));
	}

	@Test
	void validatesAccessTokenAndExtractsSubjectAndRolesPreservingPrefix() {
		String token = buildTestToken(TEST_SECRET, TEST_ISSUER, USER_UUID, "ACCESS",
				List.of("ROLE_USER", "ROLE_ADMIN"), FIXED_NOW, FIXED_NOW.plus(Duration.ofMinutes(15)));

		assertTrue(jwtValidationService.isTokenValid(token));
		Claims claims = jwtValidationService.parseAndValidateToken(token);
		assertEquals(USER_UUID, jwtValidationService.extractSubject(claims));
		assertEquals(List.of("ROLE_USER", "ROLE_ADMIN"), jwtValidationService.extractRoles(claims));
	}

	@Test
	void rejectsInvalidSignature() {
		String foreignToken = buildTestToken(OTHER_SECRET, TEST_ISSUER, USER_UUID, "ACCESS",
				List.of("ROLE_USER"), FIXED_NOW, FIXED_NOW.plus(Duration.ofMinutes(15)));

		assertFalse(jwtValidationService.isTokenValid(foreignToken));
		assertThrows(SignatureException.class, () -> jwtValidationService.parseAndValidateToken(foreignToken));
	}

	@Test
	void rejectsExpiredToken() {
		String expiredToken = buildTestToken(TEST_SECRET, TEST_ISSUER, USER_UUID, "ACCESS",
				List.of("ROLE_USER"), FIXED_NOW.minus(Duration.ofMinutes(20)), FIXED_NOW.minus(Duration.ofMinutes(5)));

		assertFalse(jwtValidationService.isTokenValid(expiredToken));
		assertThrows(ExpiredJwtException.class, () -> jwtValidationService.parseAndValidateToken(expiredToken));
	}

	@Test
	void rejectsIncorrectIssuer() {
		String wrongIssuerToken = buildTestToken(TEST_SECRET, "untrusted-issuer", USER_UUID, "ACCESS",
				List.of("ROLE_USER"), FIXED_NOW, FIXED_NOW.plus(Duration.ofMinutes(15)));

		assertFalse(jwtValidationService.isTokenValid(wrongIssuerToken));
		assertThrows(IncorrectClaimException.class, () -> jwtValidationService.parseAndValidateToken(wrongIssuerToken));
	}

	@Test
	void rejectsNonAccessTokenType() {
		String refreshToken = buildTestToken(TEST_SECRET, TEST_ISSUER, USER_UUID, "REFRESH",
				List.of("ROLE_USER"), FIXED_NOW, FIXED_NOW.plus(Duration.ofMinutes(15)));

		assertFalse(jwtValidationService.isTokenValid(refreshToken));
		assertThrows(IncorrectClaimException.class, () -> jwtValidationService.parseAndValidateToken(refreshToken));
	}

	@Test
	void rejectsMissingOrBlankSubject() {
		String missingSubToken = buildTestToken(TEST_SECRET, TEST_ISSUER, null, "ACCESS",
				List.of("ROLE_USER"), FIXED_NOW, FIXED_NOW.plus(Duration.ofMinutes(15)));
		String blankSubToken = buildTestToken(TEST_SECRET, TEST_ISSUER, "   ", "ACCESS",
				List.of("ROLE_USER"), FIXED_NOW, FIXED_NOW.plus(Duration.ofMinutes(15)));

		assertFalse(jwtValidationService.isTokenValid(missingSubToken));
		assertThrows(IllegalArgumentException.class, () -> jwtValidationService.parseAndValidateToken(missingSubToken));
		assertFalse(jwtValidationService.isTokenValid(blankSubToken));
		assertThrows(IllegalArgumentException.class, () -> jwtValidationService.parseAndValidateToken(blankSubToken));
	}

	@Test
	void rejectsMalformedToken() {
		assertFalse(jwtValidationService.isTokenValid("not.a.valid-jwt"));
		assertThrows(MalformedJwtException.class, () -> jwtValidationService.parseAndValidateToken("not.a.valid-jwt"));
	}

	private String buildTestToken(
			String secret,
			String issuer,
			String subject,
			String tokenType,
			List<String> roles,
			Instant issuedAt,
			Instant expiresAt
	) {
		SecretKey key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
		var builder = Jwts.builder()
				.id(UUID.randomUUID().toString())
				.issuer(issuer)
				.claim("tokenType", tokenType)
				.claim("roles", roles)
				.issuedAt(Date.from(issuedAt))
				.expiration(Date.from(expiresAt))
				.signWith(key, Jwts.SIG.HS256);

		if (subject != null) {
			builder.subject(subject);
		}
		return builder.compact();
	}
}
