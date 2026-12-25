package com.circleup.call.security;

import com.circleup.call.config.JwtProperties;
import org.springframework.security.oauth2.jwt.Jwt;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ValkeyAndJwtSecurityTest {

	private static final String SECRET = "test-only-call-service-jwt-signing-secret-32-bytes";
	private static final String ISSUER = "circleup-auth-service-test";
	private static final Instant NOW = Instant.parse("2026-12-23T12:00:00Z");

	private JwtProperties props;
	private JwtValidationService jwtService;
	private StringRedisTemplate redisTemplate;
	private ValueOperations<String, String> valueOps;
	private ValkeyAccessTokenVersionService versionService;

	@SuppressWarnings("unchecked")
	@BeforeEach
	void setUp() {
		props = new JwtProperties();
		props.setSecret(SECRET);
		props.setIssuer(ISSUER);
		jwtService = new JwtValidationService(props, Clock.fixed(NOW, ZoneOffset.UTC));
		redisTemplate = mock(StringRedisTemplate.class);
		valueOps = mock(ValueOperations.class);
		when(redisTemplate.opsForValue()).thenReturn(valueOps);
		versionService = new ValkeyAccessTokenVersionService(redisTemplate, props);
	}

	private String signToken(UUID sub, Object ver, String tokenType, String issuer, Instant exp) {
		SecretKey key = Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8));
		var builder = Jwts.builder()
				.issuer(issuer)
				.subject(sub.toString())
				.claim("tokenType", tokenType)
				.claim("roles", List.of("ROLE_MEMBER"))
				.expiration(Date.from(exp));
		if (ver != null) builder.claim("ver", ver);
		return builder.signWith(key, Jwts.SIG.HS256).compact();
	}

	@Test
	void validatesGoodJwtAndRejectsBadOnes() {
		UUID uid = UUID.randomUUID();
		String valid = signToken(uid, 2, "ACCESS", ISSUER, NOW.plusSeconds(600));
		assertTrue(jwtService.isTokenValid(valid));
		Jwt claims = jwtService.parseAndValidateToken(valid);
		assertEquals(uid, jwtService.extractUserId(claims));
		assertEquals(2L, JwtValidationService.extractTokenVersion(claims));

		assertFalse(jwtService.isTokenValid(signToken(uid, 1, "ACCESS", ISSUER, NOW.minusSeconds(10))));
		assertFalse(jwtService.isTokenValid(signToken(uid, 1, "REFRESH", ISSUER, NOW.plusSeconds(600))));
		assertFalse(jwtService.isTokenValid(signToken(uid, 1, "ACCESS", "wrong-issuer", NOW.plusSeconds(600))));
		assertFalse(jwtService.isTokenValid(signToken(uid, -1, "ACCESS", ISSUER, NOW.plusSeconds(600))));
		assertFalse(jwtService.isTokenValid(signToken(uid, null, "ACCESS", ISSUER, NOW.plusSeconds(600))));
		assertNull(JwtValidationService.extractTokenVersion(jwtService.parseAndValidateToken(signToken(uid, 1.5, "ACCESS", ISSUER, NOW.plusSeconds(600)))));
	}

	@Test
	void enforcesReadOnlyFailClosedValkeyTokenVersionChecks() {
		UUID uid = UUID.randomUUID();
		String key = "circleup:auth:tv:" + uid;

		when(valueOps.get(key)).thenReturn("2");
		assertEquals(AccessTokenVersionStore.ValidationStatus.VALID, versionService.validateTokenVersion(uid, 2));
		assertEquals(AccessTokenVersionStore.ValidationStatus.REVOKED, versionService.validateTokenVersion(uid, 1));

		when(valueOps.get(key)).thenReturn("DISABLED");
		assertEquals(AccessTokenVersionStore.ValidationStatus.REVOKED, versionService.validateTokenVersion(uid, 2));

		when(valueOps.get(key)).thenReturn(null);
		assertEquals(AccessTokenVersionStore.ValidationStatus.REVOKED, versionService.validateTokenVersion(uid, 2));

		when(valueOps.get(key)).thenReturn("not-a-number");
		assertEquals(AccessTokenVersionStore.ValidationStatus.REVOKED, versionService.validateTokenVersion(uid, 2));

		when(valueOps.get(anyString())).thenThrow(new DataAccessResourceFailureException("Valkey down"));
		assertEquals(AccessTokenVersionStore.ValidationStatus.UNAVAILABLE, versionService.validateTokenVersion(uid, 2));
	}

	@Test
	void rejectsHs384AlgorithmAndMissingExpiration() {
		UUID uid = UUID.randomUUID();
		SecretKey key = Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8));
		String hs384 = Jwts.builder()
				.issuer(ISSUER)
				.subject(uid.toString())
				.claim("tokenType", "ACCESS")
				.claim("roles", List.of("ROLE_MEMBER"))
				.claim("ver", 2L)
				.expiration(Date.from(NOW.plusSeconds(600)))
				.signWith(key, Jwts.SIG.HS384)
				.compact();
		assertFalse(jwtService.isTokenValid(hs384));

		String noExp = Jwts.builder()
				.issuer(ISSUER)
				.subject(uid.toString())
				.claim("tokenType", "ACCESS")
				.claim("roles", List.of("ROLE_MEMBER"))
				.claim("ver", 2L)
				.signWith(key, Jwts.SIG.HS256)
				.compact();
		assertFalse(jwtService.isTokenValid(noExp));
	}
}
