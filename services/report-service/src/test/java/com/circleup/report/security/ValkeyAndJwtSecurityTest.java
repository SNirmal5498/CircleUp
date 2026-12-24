package com.circleup.report.security;

import com.circleup.report.config.JwtProperties;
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

	private static final String SECRET = "test-only-report-service-jwt-signing-secret-32-bytes";
	private static final String WRONG_SECRET = "wrong-secret-key-for-signature-test-minimum-32-bytes";
	private static final String ISSUER = "circleup-auth-service-test";
	private static final Instant NOW = Instant.parse("2026-12-23T12:00:00Z");

	private JwtProperties props;
	private JwtValidationService jwtService;
	private ValueOperations<String, String> valueOps;
	private ValkeyAccessTokenVersionService versionService;

	@SuppressWarnings("unchecked")
	@BeforeEach
	void setUp() {
		props = new JwtProperties();
		props.setSecret(SECRET);
		props.setIssuer(ISSUER);
		jwtService = new JwtValidationService(props, Clock.fixed(NOW, ZoneOffset.UTC));
		StringRedisTemplate redisTemplate = mock(StringRedisTemplate.class);
		valueOps = mock(ValueOperations.class);
		when(redisTemplate.opsForValue()).thenReturn(valueOps);
		versionService = new ValkeyAccessTokenVersionService(redisTemplate, props);
	}

	private String signToken(String secret, String sub, Object ver, String tokenType, String issuer, Instant exp) {
		SecretKey key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
		var builder = Jwts.builder()
				.issuer(issuer)
				.subject(sub)
				.claim("tokenType", tokenType)
				.claim("roles", List.of("ROLE_USER"))
				.expiration(Date.from(exp));
		if (ver != null) builder.claim("ver", ver);
		return builder.signWith(key, Jwts.SIG.HS256).compact();
	}

	@Test
	void validatesGoodJwtAndRejectsInvalidOnes() {
		UUID uid = UUID.randomUUID();
		String valid = signToken(SECRET, uid.toString(), 2, "ACCESS", ISSUER, NOW.plusSeconds(600));
		assertTrue(jwtService.isTokenValid(valid));
		Jwt claims = jwtService.parseAndValidateToken(valid);
		assertEquals(uid, jwtService.extractUserId(claims));
		assertEquals(2L, JwtValidationService.extractTokenVersion(claims));

		assertFalse(jwtService.isTokenValid(signToken(WRONG_SECRET, uid.toString(), 2, "ACCESS", ISSUER, NOW.plusSeconds(600))));
		assertFalse(jwtService.isTokenValid(signToken(SECRET, uid.toString(), 1, "ACCESS", ISSUER, NOW.minusSeconds(10))));
		assertFalse(jwtService.isTokenValid(signToken(SECRET, uid.toString(), 1, "REFRESH", ISSUER, NOW.plusSeconds(600))));
		assertFalse(jwtService.isTokenValid(signToken(SECRET, uid.toString(), 1, "ACCESS", "wrong-issuer", NOW.plusSeconds(600))));
		assertFalse(jwtService.isTokenValid(signToken(SECRET, "not-a-uuid", 1, "ACCESS", ISSUER, NOW.plusSeconds(600))));
		assertFalse(jwtService.isTokenValid(signToken(SECRET, uid.toString(), -1, "ACCESS", ISSUER, NOW.plusSeconds(600))));
		assertFalse(jwtService.isTokenValid(signToken(SECRET, uid.toString(), null, "ACCESS", ISSUER, NOW.plusSeconds(600))));
		assertNull(JwtValidationService.extractTokenVersion(
				jwtService.parseAndValidateToken(signToken(SECRET, uid.toString(), 1.5, "ACCESS", ISSUER, NOW.plusSeconds(600)))
		));

		// RS-01: Reject HS384 and HS512 algorithm substitution even with valid secret length
		SecretKey longKey = Keys.hmacShaKeyFor("test-only-report-service-jwt-signing-secret-64-bytes-long-key-12".getBytes(StandardCharsets.UTF_8));
		JwtProperties longProps = new JwtProperties();
		longProps.setSecret("test-only-report-service-jwt-signing-secret-64-bytes-long-key-12");
		longProps.setIssuer(ISSUER);
		JwtValidationService longJwtService = new JwtValidationService(longProps, Clock.fixed(NOW, ZoneOffset.UTC));
		String hs384 = Jwts.builder().issuer(ISSUER).subject(uid.toString()).claim("tokenType", "ACCESS").claim("ver", 1)
				.expiration(Date.from(NOW.plusSeconds(600))).signWith(longKey, Jwts.SIG.HS384).compact();
		String hs512 = Jwts.builder().issuer(ISSUER).subject(uid.toString()).claim("tokenType", "ACCESS").claim("ver", 1)
				.expiration(Date.from(NOW.plusSeconds(600))).signWith(longKey, Jwts.SIG.HS512).compact();
		assertFalse(longJwtService.isTokenValid(hs384));
		assertFalse(longJwtService.isTokenValid(hs512));

		// RS-02: Reject tokens missing the exp claim
		SecretKey key = Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8));
		String noExp = Jwts.builder().issuer(ISSUER).subject(uid.toString()).claim("tokenType", "ACCESS").claim("ver", 1)
				.signWith(key, Jwts.SIG.HS256).compact();
		assertFalse(jwtService.isTokenValid(noExp));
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

		when(valueOps.get(key)).thenReturn("corrupt");
		assertEquals(AccessTokenVersionStore.ValidationStatus.REVOKED, versionService.validateTokenVersion(uid, 2));

		when(valueOps.get(anyString())).thenThrow(new DataAccessResourceFailureException("Valkey down"));
		assertEquals(AccessTokenVersionStore.ValidationStatus.UNAVAILABLE, versionService.validateTokenVersion(uid, 2));
	}
}
