package com.circleup.expense.security;

import com.circleup.expense.config.JwtProperties;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.BadJwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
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
	private static final Instant FIXED_NOW = Instant.parse("2026-12-21T10:00:00Z");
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
	void validatesAccessTokenAndExtractsUserIdRolesAndVersion() {
		String token = buildTestToken(TEST_SECRET, TEST_ISSUER, USER_UUID, "ACCESS",
				List.of("ROLE_USER", "ROLE_ADMIN"), 3L, FIXED_NOW, FIXED_NOW.plus(Duration.ofMinutes(15)));

		assertTrue(jwtValidationService.isTokenValid(token));
		Jwt claims = jwtValidationService.parseAndValidateToken(token);
		assertEquals(UUID.fromString(USER_UUID), jwtValidationService.extractUserId(claims));
		assertEquals(List.of("ROLE_USER", "ROLE_ADMIN"), jwtValidationService.extractRoles(claims));
		assertEquals(3L, JwtValidationService.extractTokenVersion(claims));
	}

	@Test
	void rejectsInvalidSignatureAndExpiredAndWrongIssuerAndRefreshToken() {
		String badSig = buildTestToken(OTHER_SECRET, TEST_ISSUER, USER_UUID, "ACCESS",
				List.of("ROLE_USER"), 0L, FIXED_NOW, FIXED_NOW.plus(Duration.ofMinutes(15)));
		assertFalse(jwtValidationService.isTokenValid(badSig));
		assertThrows(BadJwtException.class, () -> jwtValidationService.parseAndValidateToken(badSig));

		String expired = buildTestToken(TEST_SECRET, TEST_ISSUER, USER_UUID, "ACCESS",
				List.of("ROLE_USER"), 0L, FIXED_NOW.minus(Duration.ofMinutes(20)), FIXED_NOW.minus(Duration.ofMinutes(5)));
		assertFalse(jwtValidationService.isTokenValid(expired));
		assertThrows(JwtValidationService.ExpiredTokenException.class, () -> jwtValidationService.parseAndValidateToken(expired));

		String wrongIssuer = buildTestToken(TEST_SECRET, "other-issuer", USER_UUID, "ACCESS",
				List.of("ROLE_USER"), 0L, FIXED_NOW, FIXED_NOW.plus(Duration.ofMinutes(15)));
		assertFalse(jwtValidationService.isTokenValid(wrongIssuer));
		assertThrows(BadJwtException.class, () -> jwtValidationService.parseAndValidateToken(wrongIssuer));

		String refreshToken = buildTestToken(TEST_SECRET, TEST_ISSUER, USER_UUID, "REFRESH",
				List.of("ROLE_USER"), 0L, FIXED_NOW, FIXED_NOW.plus(Duration.ofMinutes(15)));
		assertFalse(jwtValidationService.isTokenValid(refreshToken));
		assertThrows(BadJwtException.class, () -> jwtValidationService.parseAndValidateToken(refreshToken));
	}

	@Test
	void rejectsMissingNonUuidSubjectMissingNegativeVersionAndMalformedToken() {
		String nonUuid = buildTestToken(TEST_SECRET, TEST_ISSUER, "not-a-uuid", "ACCESS",
				List.of("ROLE_USER"), 0L, FIXED_NOW, FIXED_NOW.plus(Duration.ofMinutes(15)));
		assertFalse(jwtValidationService.isTokenValid(nonUuid));
		Jwt nonUuidClaims = jwtValidationService.parseAndValidateToken(nonUuid);
		assertThrows(IllegalArgumentException.class, () -> jwtValidationService.extractUserId(nonUuidClaims));

		String missingVer = buildTestToken(TEST_SECRET, TEST_ISSUER, USER_UUID, "ACCESS",
				List.of("ROLE_USER"), null, FIXED_NOW, FIXED_NOW.plus(Duration.ofMinutes(15)));
		assertFalse(jwtValidationService.isTokenValid(missingVer));
		assertNull(JwtValidationService.extractTokenVersion(jwtValidationService.parseAndValidateToken(missingVer)));

		String negativeVer = buildTestToken(TEST_SECRET, TEST_ISSUER, USER_UUID, "ACCESS",
				List.of("ROLE_USER"), -1L, FIXED_NOW, FIXED_NOW.plus(Duration.ofMinutes(15)));
		assertFalse(jwtValidationService.isTokenValid(negativeVer));
		assertNull(JwtValidationService.extractTokenVersion(jwtValidationService.parseAndValidateToken(negativeVer)));

		assertFalse(jwtValidationService.isTokenValid("malformed.jwt.token"));
		assertThrows(BadJwtException.class, () -> jwtValidationService.parseAndValidateToken("malformed.jwt.token"));
	}

	@Test
	void rejectsFractionalStringAndNullTokenVersions() {
		assertEquals(0L, JwtValidationService.extractTokenVersion(Jwt.withTokenValue("fixture").header("alg", "HS256").claim("ver", 0).build()));
		assertEquals(42L, JwtValidationService.extractTokenVersion(Jwt.withTokenValue("fixture").header("alg", "HS256").claim("ver", 42L).build()));
		assertNull(JwtValidationService.extractTokenVersion(Jwt.withTokenValue("fixture").header("alg", "HS256").claim("ver", 1.5).build()));
		assertNull(JwtValidationService.extractTokenVersion(Jwt.withTokenValue("fixture").header("alg", "HS256").claim("ver", 1.0).build()));
		assertNull(JwtValidationService.extractTokenVersion(Jwt.withTokenValue("fixture").header("alg", "HS256").claim("ver", "2").build()));
		assertNull(JwtValidationService.extractTokenVersion(Jwt.withTokenValue("fixture").header("alg", "HS256").claim("ver", -3).build()));
		assertNull(JwtValidationService.extractTokenVersion(null));
	}

	private String buildTestToken(
			String secret,
			String issuer,
			String subject,
			String tokenType,
			List<String> roles,
			Long tokenVersion,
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
