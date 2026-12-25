package com.circleup.group_service.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import javax.crypto.SecretKey;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;

import com.circleup.group_service.config.JwtProperties;

import io.jsonwebtoken.Jwts;
import org.springframework.security.oauth2.jwt.Jwt;
import io.jsonwebtoken.security.Keys;
import jakarta.servlet.FilterChain;
import tools.jackson.databind.ObjectMapper;

class JwtValidationAndRevocationTest {

    private static final String SECRET = "test-group-service-jwt-secret-key-at-least-32-bytes-long";
    private static final SecretKey KEY = Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8));

    private JwtProperties props() {
        JwtProperties p = new JwtProperties();
        p.setSecret(SECRET);
        p.setIssuer("circleup-auth-service");
        return p;
    }

    private String sign(String subject, String issuer, String tokenType, Long ver, Instant exp, SecretKey key) {
        var b = Jwts.builder()
                .id(UUID.randomUUID().toString())
                .issuer(issuer)
                .subject(subject)
                .claim("tokenType", tokenType)
                .claim("roles", List.of("ROLE_USER"))
                .issuedAt(Date.from(Instant.now().minusSeconds(60)))
                .expiration(Date.from(exp));
        if (ver != null) {
            b.claim("ver", ver);
        }
        return b.signWith(key, Jwts.SIG.HS256).compact();
    }

    @Test
    void validatesClaimsAndRejectsInvalidTokens() {
        JwtValidationService svc = new JwtValidationService(props());
        UUID uid = UUID.randomUUID();
        Instant future = Instant.now().plusSeconds(600);

        String valid = sign(uid.toString(), "circleup-auth-service", "ACCESS", 2L, future, KEY);
        assertThat(svc.isTokenValid(valid)).isTrue();

        assertThat(svc.isTokenValid(sign(uid.toString(), "evil", "ACCESS", 0L, future, KEY))).isFalse();
        assertThat(svc.isTokenValid(sign(uid.toString(), "circleup-auth-service", "REFRESH", 0L, future, KEY))).isFalse();
        assertThat(svc.isTokenValid(sign("not-a-uuid", "circleup-auth-service", "ACCESS", 0L, future, KEY))).isFalse();
        assertThat(svc.isTokenValid(sign(uid.toString(), "circleup-auth-service", "ACCESS", null, future, KEY))).isFalse();
        assertThat(svc.isTokenValid(sign(uid.toString(), "circleup-auth-service", "ACCESS", 0L, Instant.now().minusSeconds(60), KEY))).isFalse();
        SecretKey wrongKey = Keys.hmacShaKeyFor("wrong-signing-secret-key-at-least-32-bytes-long!".getBytes(StandardCharsets.UTF_8));
        assertThat(svc.isTokenValid(sign(uid.toString(), "circleup-auth-service", "ACCESS", 0L, future, wrongKey))).isFalse();
    }

    @Test
    void extractTokenVersionAcceptsOnlyNonNegativeIntegralNumbers() {
        Jwt zeroInt = Jwt.withTokenValue("fixture").header("alg", "HS256").claim("ver", 0).build();
        Jwt validLong = Jwt.withTokenValue("fixture").header("alg", "HS256").claim("ver", 42L).build();
        Jwt negativeInt = Jwt.withTokenValue("fixture").header("alg", "HS256").claim("ver", -1).build();
        Jwt decimalHalf = Jwt.withTokenValue("fixture").header("alg", "HS256").claim("ver", 1.5).build();
        Jwt decimalWhole = Jwt.withTokenValue("fixture").header("alg", "HS256").claim("ver", 1.0).build();
        Jwt missing = Jwt.withTokenValue("fixture").header("alg", "HS256").subject("test").build();
        Jwt stringVal = Jwt.withTokenValue("fixture").header("alg", "HS256").claim("ver", "2").build();

        assertThat(JwtValidationService.extractTokenVersion(zeroInt)).isEqualTo(0L);
        assertThat(JwtValidationService.extractTokenVersion(validLong)).isEqualTo(42L);
        assertThat(JwtValidationService.extractTokenVersion(negativeInt)).isNull();
        assertThat(JwtValidationService.extractTokenVersion(decimalHalf)).isNull();
        assertThat(JwtValidationService.extractTokenVersion(decimalWhole)).isNull();
        assertThat(JwtValidationService.extractTokenVersion(missing)).isNull();
        assertThat(JwtValidationService.extractTokenVersion(stringVal)).isNull();
        assertThat(JwtValidationService.extractTokenVersion(null)).isNull();
    }

    @Test
    void redisTokenVersionStoreHandlesValidRevokedDisabledCorruptAndOutage() {
        @SuppressWarnings("unchecked")
        ValueOperations<String, String> valueOps = mock(ValueOperations.class);
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        when(redis.opsForValue()).thenReturn(valueOps);

        UUID uid = UUID.randomUUID();
        String key = "circleup:auth:tv:" + uid;
        RedisAccessTokenVersionService store = new RedisAccessTokenVersionService(redis, props());

        when(valueOps.get(key)).thenReturn("3");
        assertThat(store.validateTokenVersion(uid, 3L)).isEqualTo(AccessTokenVersionStore.ValidationStatus.VALID);
        assertThat(store.validateTokenVersion(uid, 2L)).isEqualTo(AccessTokenVersionStore.ValidationStatus.REVOKED);

        when(valueOps.get(key)).thenReturn("DISABLED");
        assertThat(store.validateTokenVersion(uid, 3L)).isEqualTo(AccessTokenVersionStore.ValidationStatus.REVOKED);

        when(valueOps.get(key)).thenReturn("corrupt-val");
        assertThat(store.validateTokenVersion(uid, 3L)).isEqualTo(AccessTokenVersionStore.ValidationStatus.REVOKED);

        when(valueOps.get(key)).thenReturn(null);
        assertThat(store.validateTokenVersion(uid, 3L)).isEqualTo(AccessTokenVersionStore.ValidationStatus.REVOKED);

        when(valueOps.get(key)).thenThrow(new DataAccessResourceFailureException("Redis down"));
        assertThat(store.validateTokenVersion(uid, 3L)).isEqualTo(AccessTokenVersionStore.ValidationStatus.UNAVAILABLE);
    }

    @Test
    void filterAndEntryPointReturn503WhenRevocationStoreUnavailable() throws Exception {
        JwtValidationService svc = new JwtValidationService(props());
        UUID uid = UUID.randomUUID();
        String token = sign(uid.toString(), "circleup-auth-service", "ACCESS", 0L, Instant.now().plusSeconds(600), KEY);

        AccessTokenVersionStore unavailable = mock(AccessTokenVersionStore.class);
        when(unavailable.validateTokenVersion(eq(uid), anyLong()))
                .thenReturn(AccessTokenVersionStore.ValidationStatus.UNAVAILABLE);

        JwtAuthenticationFilter filter = new JwtAuthenticationFilter(svc, unavailable);
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/groups");
        req.addHeader(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        MockHttpServletResponse res = new MockHttpServletResponse();

        final boolean[] authenticated = {true};
        FilterChain chain = (r, s) -> authenticated[0] = SecurityContextHolder.getContext().getAuthentication() != null;

        try {
            filter.doFilter(req, res, chain);
            assertThat(authenticated[0]).isFalse();

            SecurityAuthenticationEntryPoint entryPoint =
                    new SecurityAuthenticationEntryPoint(new SecurityErrorResponseWriter(new ObjectMapper()));
            entryPoint.commence(req, res, new InsufficientAuthenticationException("auth required"));

            assertThat(res.getStatus()).isEqualTo(503);
            assertThat(res.getContentAsString()).contains("AUTH_REVOCATION_UNAVAILABLE");
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    void rejectsHs384AlgorithmAndMissingExpiration() {
        JwtValidationService svc = new JwtValidationService(props());
        UUID uid = UUID.randomUUID();
        Instant future = Instant.now().plusSeconds(600);

        String hs384 = Jwts.builder()
                .id(UUID.randomUUID().toString())
                .issuer("circleup-auth-service")
                .subject(uid.toString())
                .claim("tokenType", "ACCESS")
                .claim("roles", List.of("ROLE_USER"))
                .claim("ver", 0L)
                .issuedAt(Date.from(Instant.now().minusSeconds(60)))
                .expiration(Date.from(future))
                .signWith(KEY, Jwts.SIG.HS384)
                .compact();
        assertThat(svc.isTokenValid(hs384)).isFalse();

        String noExp = Jwts.builder()
                .id(UUID.randomUUID().toString())
                .issuer("circleup-auth-service")
                .subject(uid.toString())
                .claim("tokenType", "ACCESS")
                .claim("roles", List.of("ROLE_USER"))
                .claim("ver", 0L)
                .issuedAt(Date.from(Instant.now().minusSeconds(60)))
                .signWith(KEY, Jwts.SIG.HS256)
                .compact();
        assertThat(svc.isTokenValid(noExp)).isFalse();
    }
}
