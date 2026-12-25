package com.circleup.event.security;

import com.circleup.event.config.JwtProperties;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jwt.JWTClaimsSet;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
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
	private static final String TEST_SECRET_64_BYTES =
			"test-only-jwt-signing-secret-key-that-is-64-bytes-long-for-hs512";
	private static final String TEST_ISSUER = "circleup-auth-service-test";
	private static final Instant FIXED_NOW = Instant.parse("2026-12-23T10:00:00Z");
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
		String token = TestJwtHelper.buildToken(TEST_SECRET, TEST_ISSUER, USER_UUID, "ACCESS",
				List.of("ROLE_USER", "ROLE_ADMIN"), 4L, FIXED_NOW, FIXED_NOW.plus(Duration.ofMinutes(15)));

		assertTrue(jwtValidationService.isTokenValid(token));
		JWTClaimsSet claims = jwtValidationService.parseAndValidateToken(token);
		assertEquals(UUID.fromString(USER_UUID), jwtValidationService.extractUserId(claims));
		assertEquals(List.of("ROLE_USER", "ROLE_ADMIN"), jwtValidationService.extractRoles(claims));
		assertEquals(4L, JwtValidationService.extractTokenVersion(claims));
	}

	@Test
	void rejectsInvalidSignatureExpiredNotBeforeWrongIssuerUnsupportedAlgMissingExpAndRefreshToken() {
		String badSig = TestJwtHelper.buildToken(OTHER_SECRET, TEST_ISSUER, USER_UUID, "ACCESS",
				List.of("ROLE_USER"), 0L, FIXED_NOW, FIXED_NOW.plus(Duration.ofMinutes(15)));
		assertFalse(jwtValidationService.isTokenValid(badSig));
		JwtValidationException badSigEx = assertThrows(JwtValidationException.class,
				() -> jwtValidationService.parseAndValidateToken(badSig));
		assertEquals(JwtValidationException.Reason.INVALID_SIGNATURE, badSigEx.getReason());

		String expired = TestJwtHelper.buildToken(TEST_SECRET, TEST_ISSUER, USER_UUID, "ACCESS",
				List.of("ROLE_USER"), 0L, FIXED_NOW.minus(Duration.ofMinutes(20)), FIXED_NOW.minus(Duration.ofMinutes(5)));
		assertFalse(jwtValidationService.isTokenValid(expired));
		JwtValidationException expiredEx = assertThrows(JwtValidationException.class,
				() -> jwtValidationService.parseAndValidateToken(expired));
		assertEquals(JwtValidationException.Reason.TOKEN_EXPIRED, expiredEx.getReason());

		String notYetValid = TestJwtHelper.buildToken(TEST_SECRET, TEST_ISSUER, USER_UUID, "ACCESS",
				List.of("ROLE_USER"), 0L, FIXED_NOW, FIXED_NOW.plus(Duration.ofMinutes(5)),
				FIXED_NOW.plus(Duration.ofMinutes(20)), JWSAlgorithm.HS256);
		assertFalse(jwtValidationService.isTokenValid(notYetValid));
		JwtValidationException nbfEx = assertThrows(JwtValidationException.class,
				() -> jwtValidationService.parseAndValidateToken(notYetValid));
		assertEquals(JwtValidationException.Reason.TOKEN_NOT_YET_VALID, nbfEx.getReason());

		String wrongIssuer = TestJwtHelper.buildToken(TEST_SECRET, "untrusted-issuer", USER_UUID, "ACCESS",
				List.of("ROLE_USER"), 0L, FIXED_NOW, FIXED_NOW.plus(Duration.ofMinutes(15)));
		assertFalse(jwtValidationService.isTokenValid(wrongIssuer));
		JwtValidationException issuerEx = assertThrows(JwtValidationException.class,
				() -> jwtValidationService.parseAndValidateToken(wrongIssuer));
		assertEquals(JwtValidationException.Reason.INVALID_ISSUER, issuerEx.getReason());

		String refresh = TestJwtHelper.buildToken(TEST_SECRET, TEST_ISSUER, USER_UUID, "REFRESH",
				List.of("ROLE_USER"), 0L, FIXED_NOW, FIXED_NOW.plus(Duration.ofMinutes(15)));
		assertFalse(jwtValidationService.isTokenValid(refresh));
		JwtValidationException refreshEx = assertThrows(JwtValidationException.class,
				() -> jwtValidationService.parseAndValidateToken(refresh));
		assertEquals(JwtValidationException.Reason.INVALID_TOKEN_TYPE, refreshEx.getReason());

		String wrongAlg = TestJwtHelper.buildToken(TEST_SECRET_64_BYTES, TEST_ISSUER, USER_UUID, "ACCESS",
				List.of("ROLE_USER"), 0L, FIXED_NOW, null,
				FIXED_NOW.plus(Duration.ofMinutes(15)), JWSAlgorithm.HS512);
		assertFalse(jwtValidationService.isTokenValid(wrongAlg));
		JwtValidationException algEx = assertThrows(JwtValidationException.class,
				() -> jwtValidationService.parseAndValidateToken(wrongAlg));
		assertEquals(JwtValidationException.Reason.UNSUPPORTED_ALGORITHM, algEx.getReason());

		String missingExp = TestJwtHelper.buildToken(TEST_SECRET, TEST_ISSUER, USER_UUID, "ACCESS",
				List.of("ROLE_USER"), 0L, FIXED_NOW, null);
		assertFalse(jwtValidationService.isTokenValid(missingExp));
		JwtValidationException expEx = assertThrows(JwtValidationException.class,
				() -> jwtValidationService.parseAndValidateToken(missingExp));
		assertEquals(JwtValidationException.Reason.MISSING_EXPIRATION, expEx.getReason());
	}

	@Test
	void rejectsNonUuidSubjectMissingOrNegativeVersionAndMalformedJwt() {
		String nonUuid = TestJwtHelper.buildToken(TEST_SECRET, TEST_ISSUER, "not-a-uuid", "ACCESS",
				List.of("ROLE_USER"), 0L, FIXED_NOW, FIXED_NOW.plus(Duration.ofMinutes(15)));
		assertFalse(jwtValidationService.isTokenValid(nonUuid));
		JWTClaimsSet nonUuidClaims = jwtValidationService.parseAndValidateToken(nonUuid);
		assertThrows(IllegalArgumentException.class, () -> jwtValidationService.extractUserId(nonUuidClaims));

		String missingVer = TestJwtHelper.buildToken(TEST_SECRET, TEST_ISSUER, USER_UUID, "ACCESS",
				List.of("ROLE_USER"), null, FIXED_NOW, FIXED_NOW.plus(Duration.ofMinutes(15)));
		assertFalse(jwtValidationService.isTokenValid(missingVer));
		assertNull(JwtValidationService.extractTokenVersion(jwtValidationService.parseAndValidateToken(missingVer)));

		String negativeVer = TestJwtHelper.buildToken(TEST_SECRET, TEST_ISSUER, USER_UUID, "ACCESS",
				List.of("ROLE_USER"), -1L, FIXED_NOW, FIXED_NOW.plus(Duration.ofMinutes(15)));
		assertFalse(jwtValidationService.isTokenValid(negativeVer));
		assertNull(JwtValidationService.extractTokenVersion(jwtValidationService.parseAndValidateToken(negativeVer)));

		assertFalse(jwtValidationService.isTokenValid("malformed.jwt"));
		JwtValidationException malformedEx = assertThrows(JwtValidationException.class,
				() -> jwtValidationService.parseAndValidateToken("malformed.jwt"));
		assertEquals(JwtValidationException.Reason.MALFORMED_TOKEN, malformedEx.getReason());
	}
}
