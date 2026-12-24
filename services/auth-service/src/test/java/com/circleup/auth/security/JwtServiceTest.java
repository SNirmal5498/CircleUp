package com.circleup.auth.security;

import com.circleup.auth.config.JwtProperties;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JwtServiceTest {

	private static final String TEST_SECRET = "test-only-jwt-signing-secret-key-at-least-32-bytes";
	private static final String OTHER_SECRET = "different-test-only-signing-secret-key-32-bytes";
	private static final String TEST_ISSUER = "circleup-auth-service-test";
	private static final Instant FIXED_NOW = Instant.parse("2026-12-14T10:00:00Z");

	private JwtProperties properties;
	private JwtService jwtService;

	@BeforeEach
	void setUp() {
		properties = new JwtProperties();
		properties.setSecret(TEST_SECRET);
		properties.setIssuer(TEST_ISSUER);
		properties.setAccessTokenExpiration(Duration.ofMinutes(15));

		jwtService = new JwtService(properties, Clock.fixed(FIXED_NOW, ZoneOffset.UTC));
	}

	@Test
	void generatesAccessTokenWithExpectedClaimsAndNoSensitiveData() {
		String token = jwtService.generateAccessToken("user-123", List.of("ROLE_USER"));

		assertNotNull(token);
		assertEquals(3, token.split("\\.").length);

		Jwt claims = jwtService.parseAndValidateToken(token);
		assertEquals("user-123", claims.getSubject());
		assertEquals(TEST_ISSUER, claims.getClaimAsString("iss"));
		assertEquals("ACCESS", claims.getClaimAsString("tokenType"));
		assertEquals(List.of("ROLE_USER"), jwtService.extractRoles(token));
		assertEquals(FIXED_NOW.plus(Duration.ofMinutes(15)), jwtService.extractExpiration(token));
		assertFalse(claims.hasClaim("password"));
	}

	@Test
	void validatesTokenAndExtractsSubject() {
		String token = jwtService.generateAccessToken("member@circleup.local", List.of("ROLE_USER"));

		assertTrue(jwtService.isTokenValid(token));
		assertEquals("member@circleup.local", jwtService.extractSubject(token));
	}

	@Test
	void accessTokenRemainsCompatibleWithTheLegacyVerifier() {
		String token = jwtService.generateAccessToken("user-123", List.of("ROLE_USER"), 7L);
		SecretKey key = Keys.hmacShaKeyFor(TEST_SECRET.getBytes(StandardCharsets.UTF_8));
		var claims = Jwts.parser()
				.verifyWith(key)
				.clock(() -> Date.from(FIXED_NOW))
				.build()
				.parseSignedClaims(token)
				.getPayload();

		assertEquals(TEST_ISSUER, claims.getIssuer());
		assertEquals("user-123", claims.getSubject());
		assertEquals("ACCESS", claims.get("tokenType"));
		assertEquals(List.of("ROLE_USER"), claims.get("roles"));
		assertEquals(7L, ((Number) claims.get("ver")).longValue());
	}

	@Test
	void rejectsCompressedAccessToken() {
		SecretKey key = Keys.hmacShaKeyFor(TEST_SECRET.getBytes(StandardCharsets.UTF_8));
		String token = Jwts.builder()
				.issuer(TEST_ISSUER)
				.subject("user-123")
				.claim("tokenType", "ACCESS")
				.expiration(Date.from(FIXED_NOW.plus(Duration.ofMinutes(15))))
				.compressWith(Jwts.ZIP.DEF)
				.signWith(key, Jwts.SIG.HS256)
				.compact();

		assertFalse(jwtService.isTokenValid(token));
		assertThrows(BadJwtException.class, () -> jwtService.parseAndValidateToken(token));
	}

	@Test
	void rejectsExpiredToken() {
		String token = jwtService.generateAccessToken("user-123");

		JwtService laterJwtService = new JwtService(
				properties,
				Clock.fixed(FIXED_NOW.plus(Duration.ofMinutes(16)), ZoneOffset.UTC)
		);

		assertFalse(laterJwtService.isTokenValid(token));
		assertThrows(JwtService.ExpiredTokenException.class, () -> laterJwtService.parseAndValidateToken(token));
	}

	@Test
	void rejectsTokenWithInvalidSignature() {
		JwtProperties otherProperties = new JwtProperties();
		otherProperties.setSecret(OTHER_SECRET);
		otherProperties.setIssuer(TEST_ISSUER);
		otherProperties.setAccessTokenExpiration(Duration.ofMinutes(15));

		JwtService otherSigner = new JwtService(otherProperties, Clock.fixed(FIXED_NOW, ZoneOffset.UTC));
		String foreignSignedToken = otherSigner.generateAccessToken("user-123");

		assertFalse(jwtService.isTokenValid(foreignSignedToken));
		assertThrows(BadJwtException.class, () -> jwtService.parseAndValidateToken(foreignSignedToken));
	}

	@Test
	void rejectsTokenWithInvalidIssuer() {
		JwtProperties wrongIssuerProperties = new JwtProperties();
		wrongIssuerProperties.setSecret(TEST_SECRET);
		wrongIssuerProperties.setIssuer("untrusted-issuer");
		wrongIssuerProperties.setAccessTokenExpiration(Duration.ofMinutes(15));

		JwtService wrongIssuerService = new JwtService(
				wrongIssuerProperties,
				Clock.fixed(FIXED_NOW, ZoneOffset.UTC)
		);
		String wrongIssuerToken = wrongIssuerService.generateAccessToken("user-123");

		assertFalse(jwtService.isTokenValid(wrongIssuerToken));
		assertThrows(BadJwtException.class, () -> jwtService.parseAndValidateToken(wrongIssuerToken));
	}

	@Test
	void rejectsNonAccessTokenType() {
		SecretKey key = Keys.hmacShaKeyFor(TEST_SECRET.getBytes(StandardCharsets.UTF_8));
		String refreshLikeToken = Jwts.builder()
				.issuer(TEST_ISSUER)
				.subject("user-123")
				.claim("tokenType", "REFRESH")
				.issuedAt(Date.from(FIXED_NOW))
				.expiration(Date.from(FIXED_NOW.plus(Duration.ofMinutes(15))))
				.signWith(key, Jwts.SIG.HS256)
				.compact();

		assertFalse(jwtService.isTokenValid(refreshLikeToken));
		assertThrows(BadJwtException.class, () -> jwtService.parseAndValidateToken(refreshLikeToken));
	}

	@Test
	void rejectsTokenMissingSubject() {
		SecretKey key = Keys.hmacShaKeyFor(TEST_SECRET.getBytes(StandardCharsets.UTF_8));
		String noSubToken = Jwts.builder()
				.issuer(TEST_ISSUER)
				.claim("tokenType", "ACCESS")
				.issuedAt(Date.from(FIXED_NOW))
				.expiration(Date.from(FIXED_NOW.plus(Duration.ofMinutes(15))))
				.signWith(key, Jwts.SIG.HS256)
				.compact();

		assertFalse(jwtService.isTokenValid(noSubToken));
		assertThrows(IllegalArgumentException.class, () -> jwtService.parseAndValidateToken(noSubToken));
	}

	@Test
	void handlesMissingOrMalformedRolesClaimSafely() {
		SecretKey key = Keys.hmacShaKeyFor(TEST_SECRET.getBytes(StandardCharsets.UTF_8));
		String stringRolesToken = Jwts.builder()
				.issuer(TEST_ISSUER)
				.subject("user-123")
				.claim("tokenType", "ACCESS")
				.claim("roles", "ROLE_ADMIN")
				.issuedAt(Date.from(FIXED_NOW))
				.expiration(Date.from(FIXED_NOW.plus(Duration.ofMinutes(15))))
				.signWith(key, Jwts.SIG.HS256)
				.compact();

		assertEquals(List.of(), jwtService.extractRoles(stringRolesToken));

		String mixedRolesToken = Jwts.builder()
				.issuer(TEST_ISSUER)
				.subject("user-123")
				.claim("tokenType", "ACCESS")
				.claim("roles", java.util.Arrays.asList("ROLE_USER", "", "  ", 42, null))
				.issuedAt(Date.from(FIXED_NOW))
				.expiration(Date.from(FIXED_NOW.plus(Duration.ofMinutes(15))))
				.signWith(key, Jwts.SIG.HS256)
				.compact();

		assertEquals(List.of("ROLE_USER"), jwtService.extractRoles(mixedRolesToken));
	}

	@Test
	void rejectsUnsupportedAlgorithmAndMissingExpiration() throws Exception {
		SecretKey key = Keys.hmacShaKeyFor(TEST_SECRET.getBytes(StandardCharsets.UTF_8));
		String noExpToken = Jwts.builder()
				.issuer(TEST_ISSUER)
				.subject("user-123")
				.claim("tokenType", "ACCESS")
				.claim("roles", List.of("ROLE_USER"))
				.issuedAt(Date.from(FIXED_NOW))
				.signWith(key, Jwts.SIG.HS256)
				.compact();

		assertFalse(jwtService.isTokenValid(noExpToken));
		assertThrows(org.springframework.security.oauth2.jwt.JwtException.class, () -> jwtService.parseAndValidateToken(noExpToken));

		String header = java.util.Base64.getUrlEncoder().withoutPadding()
				.encodeToString("{\"alg\":\"HS384\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));
		String payload = java.util.Base64.getUrlEncoder().withoutPadding()
				.encodeToString(("{\"iss\":\"" + TEST_ISSUER + "\",\"sub\":\"user-123\",\"tokenType\":\"ACCESS\",\"ver\":0,\"exp\":" + FIXED_NOW.plus(Duration.ofMinutes(15)).getEpochSecond() + "}").getBytes(StandardCharsets.UTF_8));
		String signingInput = header + "." + payload;
		javax.crypto.Mac mac = javax.crypto.Mac.getInstance("HmacSHA384");
		mac.init(new javax.crypto.spec.SecretKeySpec(TEST_SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA384"));
		String hs384Token = signingInput + "." + java.util.Base64.getUrlEncoder().withoutPadding()
				.encodeToString(mac.doFinal(signingInput.getBytes(StandardCharsets.US_ASCII)));

		assertFalse(jwtService.isTokenValid(hs384Token));
		assertThrows(org.springframework.security.oauth2.jwt.JwtException.class, () -> jwtService.parseAndValidateToken(hs384Token));
	}
}
