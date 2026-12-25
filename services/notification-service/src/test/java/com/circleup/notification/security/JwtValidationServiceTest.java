package com.circleup.notification.security;

import com.circleup.notification.config.JwtProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtValidationServiceTest {

	private static final String SECRET = "test-only-notification-jwt-signing-secret-32-bytes";
	private static final String ISSUER = "circleup-auth-service-test";
	private static final Instant NOW = Instant.parse("2026-12-24T06:00:00Z");

	private SecretKey key;
	private JwtValidationService service;

	@BeforeEach
	void setUp() {
		JwtProperties props = new JwtProperties();
		props.setSecret(SECRET);
		props.setIssuer(ISSUER);
		key = Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8));
		service = new JwtValidationService(props, Clock.fixed(NOW, ZoneOffset.UTC));
	}

	@Test
	void validatesWellFormedHs256AccessToken() {
		UUID userId = UUID.randomUUID();
		String token = Jwts.builder()
				.subject(userId.toString())
				.issuer(ISSUER)
				.issuedAt(Date.from(NOW))
				.expiration(Date.from(NOW.plusSeconds(900)))
				.claim("tokenType", "ACCESS")
				.claim("ver", 2)
				.claim("roles", List.of("ROLE_USER"))
				.signWith(key, Jwts.SIG.HS256)
				.compact();

		Claims claims = service.parseAndValidateToken(token);
		assertThat(service.extractUserId(claims)).isEqualTo(userId);
		assertThat(JwtValidationService.extractTokenVersion(claims)).isEqualTo(2L);
		assertThat(service.extractRoles(claims)).containsExactly("ROLE_USER");
		assertThat(service.isTokenValid(token)).isTrue();
	}

	@Test
	void rejectsHs384AndHs512AlgorithmSubstitution() {
		SecretKey hs512Key = Keys.hmacShaKeyFor(
				"test-only-notification-jwt-signing-secret-which-is-at-least-64-bytes-long".getBytes(StandardCharsets.UTF_8)
		);
		String hs384Token = Jwts.builder()
				.subject(UUID.randomUUID().toString())
				.issuer(ISSUER)
				.expiration(Date.from(NOW.plusSeconds(900)))
				.claim("tokenType", "ACCESS")
				.claim("ver", 1)
				.signWith(key, Jwts.SIG.HS384)
				.compact();
		String hs512Token = Jwts.builder()
				.subject(UUID.randomUUID().toString())
				.issuer(ISSUER)
				.expiration(Date.from(NOW.plusSeconds(900)))
				.claim("tokenType", "ACCESS")
				.claim("ver", 1)
				.signWith(hs512Key, Jwts.SIG.HS512)
				.compact();

		assertThatThrownBy(() -> service.parseAndValidateToken(hs384Token)).isInstanceOf(JwtException.class);
		assertThatThrownBy(() -> service.parseAndValidateToken(hs512Token)).isInstanceOf(JwtException.class);
	}

	@Test
	void rejectsMissingExpirationAndExpiredToken() {
		String missingExp = Jwts.builder()
				.subject(UUID.randomUUID().toString())
				.issuer(ISSUER)
				.claim("tokenType", "ACCESS")
				.claim("ver", 1)
				.signWith(key, Jwts.SIG.HS256)
				.compact();
		String expired = Jwts.builder()
				.subject(UUID.randomUUID().toString())
				.issuer(ISSUER)
				.expiration(Date.from(NOW.minusSeconds(10)))
				.claim("tokenType", "ACCESS")
				.claim("ver", 1)
				.signWith(key, Jwts.SIG.HS256)
				.compact();

		assertThatThrownBy(() -> service.parseAndValidateToken(missingExp))
				.isInstanceOf(JwtException.class)
				.hasMessageContaining("exp");
		assertThatThrownBy(() -> service.parseAndValidateToken(expired)).isInstanceOf(JwtException.class);
	}

	@Test
	void rejectsWrongIssuerWrongTokenTypeMalformedAndNonUuidSubject() {
		String wrongIssuer = Jwts.builder()
				.subject(UUID.randomUUID().toString())
				.issuer("other-issuer")
				.expiration(Date.from(NOW.plusSeconds(900)))
				.claim("tokenType", "ACCESS")
				.claim("ver", 1)
				.signWith(key, Jwts.SIG.HS256)
				.compact();
		String wrongType = Jwts.builder()
				.subject(UUID.randomUUID().toString())
				.issuer(ISSUER)
				.expiration(Date.from(NOW.plusSeconds(900)))
				.claim("tokenType", "REFRESH")
				.claim("ver", 1)
				.signWith(key, Jwts.SIG.HS256)
				.compact();
		String badSub = Jwts.builder()
				.subject("not-a-uuid")
				.issuer(ISSUER)
				.expiration(Date.from(NOW.plusSeconds(900)))
				.claim("tokenType", "ACCESS")
				.claim("ver", 1)
				.signWith(key, Jwts.SIG.HS256)
				.compact();

		assertThat(service.isTokenValid(wrongIssuer)).isFalse();
		assertThat(service.isTokenValid(wrongType)).isFalse();
		assertThat(service.isTokenValid(badSub)).isFalse();
		assertThat(service.isTokenValid("malformed.jwt.token")).isFalse();
	}
}
