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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JwtValidationServiceTest {

	private static final String TEST_SECRET = "test-only-jwt-signing-secret-key-at-least-32-bytes";
	private static final String OTHER_SECRET = "different-test-only-signing-secret-key-32-bytes";
	private static final String TEST_ISSUER = "circleup-auth-service-test";
	private static final Instant FIXED_NOW = Instant.parse("2026-12-17T10:00:00Z");
	private static final String USER_UUID = "550e8400-e29b-41d4-a716-446655440000";

	private JwtValidationService jwtValidationService;

	@BeforeEach
	void setUp() {
		JwtProperties properties = new JwtProperties();
		properties.setSecret(TEST_SECRET);
		properties.setIssuer(TEST_ISSUER);

		jwtValidationService = new JwtValidationService(properties, Clock.fixed(FIXED_NOW, ZoneOffset.UTC));
	}

	@Test
	void validatesAccessTokenAndExtractsSubjectRolesAndVersion() {
		String token = buildTestToken(TEST_SECRET, TEST_ISSUER, USER_UUID, "ACCESS",
				List.of("ROLE_USER", "ROLE_ADMIN"), 2L, FIXED_NOW, FIXED_NOW.plus(Duration.ofMinutes(15)));

		assertTrue(jwtValidationService.isTokenValid(token));
		Claims claims = jwtValidationService.parseAndValidateToken(token);
		assertEquals(USER_UUID, jwtValidationService.extractSubject(claims));
		assertEquals(UUID.fromString(USER_UUID), jwtValidationService.extractUserId(claims));
		assertEquals(List.of("ROLE_USER", "ROLE_ADMIN"), jwtValidationService.extractRoles(claims));
		assertEquals(2L, JwtValidationService.extractTokenVersion(claims));
	}

	@Test
	void rejectsInvalidSignatureExpiredWrongIssuerRefreshAndMalformed() {
		String foreignToken = buildTestToken(OTHER_SECRET, TEST_ISSUER, USER_UUID, "ACCESS",
				List.of("ROLE_USER"), 0L, FIXED_NOW, FIXED_NOW.plus(Duration.ofMinutes(15)));
		assertFalse(jwtValidationService.isTokenValid(foreignToken));
		assertThrows(SignatureException.class, () -> jwtValidationService.parseAndValidateToken(foreignToken));

		String expiredToken = buildTestToken(TEST_SECRET, TEST_ISSUER, USER_UUID, "ACCESS",
				List.of("ROLE_USER"), 0L, FIXED_NOW.minus(Duration.ofMinutes(20)), FIXED_NOW.minus(Duration.ofMinutes(5)));
		assertFalse(jwtValidationService.isTokenValid(expiredToken));
		assertThrows(ExpiredJwtException.class, () -> jwtValidationService.parseAndValidateToken(expiredToken));

		String wrongIssuerToken = buildTestToken(TEST_SECRET, "untrusted-issuer", USER_UUID, "ACCESS",
				List.of("ROLE_USER"), 0L, FIXED_NOW, FIXED_NOW.plus(Duration.ofMinutes(15)));
		assertFalse(jwtValidationService.isTokenValid(wrongIssuerToken));
		assertThrows(IncorrectClaimException.class, () -> jwtValidationService.parseAndValidateToken(wrongIssuerToken));

		String refreshToken = buildTestToken(TEST_SECRET, TEST_ISSUER, USER_UUID, "REFRESH",
				List.of("ROLE_USER"), 0L, FIXED_NOW, FIXED_NOW.plus(Duration.ofMinutes(15)));
		assertFalse(jwtValidationService.isTokenValid(refreshToken));
		assertThrows(IncorrectClaimException.class, () -> jwtValidationService.parseAndValidateToken(refreshToken));

		assertFalse(jwtValidationService.isTokenValid("not.a.valid-jwt"));
		assertThrows(MalformedJwtException.class, () -> jwtValidationService.parseAndValidateToken("not.a.valid-jwt"));
	}

	@Test
	void rejectsMissingBlankNonUuidSubjectAndInvalidOrFractionalTokenVersions() {
		String missingSubToken = buildTestToken(TEST_SECRET, TEST_ISSUER, null, "ACCESS",
				List.of("ROLE_USER"), 0L, FIXED_NOW, FIXED_NOW.plus(Duration.ofMinutes(15)));
		String blankSubToken = buildTestToken(TEST_SECRET, TEST_ISSUER, "   ", "ACCESS",
				List.of("ROLE_USER"), 0L, FIXED_NOW, FIXED_NOW.plus(Duration.ofMinutes(15)));
		String nonUuidSubToken = buildTestToken(TEST_SECRET, TEST_ISSUER, "not-a-uuid", "ACCESS",
				List.of("ROLE_USER"), 0L, FIXED_NOW, FIXED_NOW.plus(Duration.ofMinutes(15)));

		assertFalse(jwtValidationService.isTokenValid(missingSubToken));
		assertFalse(jwtValidationService.isTokenValid(blankSubToken));
		assertFalse(jwtValidationService.isTokenValid(nonUuidSubToken));

		String missingVer = buildTestToken(TEST_SECRET, TEST_ISSUER, USER_UUID, "ACCESS",
				List.of("ROLE_USER"), null, FIXED_NOW, FIXED_NOW.plus(Duration.ofMinutes(15)));
		String negativeVer = buildTestToken(TEST_SECRET, TEST_ISSUER, USER_UUID, "ACCESS",
				List.of("ROLE_USER"), -1L, FIXED_NOW, FIXED_NOW.plus(Duration.ofMinutes(15)));
		String fractionalVer = buildTestToken(TEST_SECRET, TEST_ISSUER, USER_UUID, "ACCESS",
				List.of("ROLE_USER"), 1.5, FIXED_NOW, FIXED_NOW.plus(Duration.ofMinutes(15)));
		String decimalWholeVer = buildTestToken(TEST_SECRET, TEST_ISSUER, USER_UUID, "ACCESS",
				List.of("ROLE_USER"), 1.0, FIXED_NOW, FIXED_NOW.plus(Duration.ofMinutes(15)));

		assertFalse(jwtValidationService.isTokenValid(missingVer));
		assertFalse(jwtValidationService.isTokenValid(negativeVer));
		assertFalse(jwtValidationService.isTokenValid(fractionalVer));
		assertFalse(jwtValidationService.isTokenValid(decimalWholeVer));

		assertNull(JwtValidationService.extractTokenVersion(Jwts.claims().add("ver", "2").build()));
		assertNull(JwtValidationService.extractTokenVersion(null));
	}

	private String buildTestToken(
			String secret,
			String issuer,
			String subject,
			String tokenType,
			List<String> roles,
			Object tokenVersion,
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
		if (tokenVersion != null) {
			builder.claim("ver", tokenVersion);
		}
		return builder.compact();
	}

	@org.junit.jupiter.api.Test
	void rejectsHs384AlgorithmAndMissingExpiration() throws Exception {
		UUID uid = UUID.randomUUID();
		String noExp = Jwts.builder()
				.id(UUID.randomUUID().toString())
				.issuer(TEST_ISSUER)
				.subject(uid.toString())
				.claim("tokenType", "ACCESS")
				.claim("roles", List.of("ROLE_USER"))
				.claim("ver", 0L)
				.issuedAt(Date.from(FIXED_NOW))
				.signWith(Keys.hmacShaKeyFor(TEST_SECRET.getBytes(StandardCharsets.UTF_8)), Jwts.SIG.HS256)
				.compact();
		org.junit.jupiter.api.Assertions.assertFalse(jwtValidationService.isTokenValid(noExp));

		String header = java.util.Base64.getUrlEncoder().withoutPadding()
				.encodeToString("{\"alg\":\"HS384\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));
		String payload = java.util.Base64.getUrlEncoder().withoutPadding()
				.encodeToString(("{\"iss\":\"" + TEST_ISSUER + "\",\"sub\":\"" + uid + "\",\"tokenType\":\"ACCESS\",\"ver\":0,\"exp\":" + FIXED_NOW.plusSeconds(600).getEpochSecond() + "}").getBytes(StandardCharsets.UTF_8));
		String signingInput = header + "." + payload;
		javax.crypto.Mac mac = javax.crypto.Mac.getInstance("HmacSHA384");
		mac.init(new javax.crypto.spec.SecretKeySpec(TEST_SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA384"));
		String hs384 = signingInput + "." + java.util.Base64.getUrlEncoder().withoutPadding()
				.encodeToString(mac.doFinal(signingInput.getBytes(StandardCharsets.US_ASCII)));
		org.junit.jupiter.api.Assertions.assertFalse(jwtValidationService.isTokenValid(hs384));
	}
}
