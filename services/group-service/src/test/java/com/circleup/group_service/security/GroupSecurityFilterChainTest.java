package com.circleup.group_service.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import javax.crypto.SecretKey;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

/**
 * End-to-end tests through the real Spring Security filter chain, JWT filter,
 * CorrelationIdFilter, AuthenticationEntryPoint, and ADR 0001 error writer.
 */
@SpringBootTest
@ActiveProfiles("test")
class GroupSecurityFilterChainTest {

    private static final String TEST_SECRET = "test-group-service-jwt-secret-key-at-least-32-bytes-long";
    private static final SecretKey TEST_KEY = Keys.hmacShaKeyFor(TEST_SECRET.getBytes(StandardCharsets.UTF_8));
    private static final SecretKey WRONG_KEY = Keys.hmacShaKeyFor(
            "completely-different-signing-key-at-least-32-bytes!".getBytes(StandardCharsets.UTF_8));
    private static final String ISSUER = "circleup-auth-service";

    @Autowired
    private WebApplicationContext context;

    @MockitoBean
    private AccessTokenVersionStore tokenVersionStore;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        reset(tokenVersionStore);
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(springSecurity())
                .build();
    }

    private String signToken(String subject, String issuer, String tokenType, Object ver, Instant exp, SecretKey key) {
        var builder = Jwts.builder()
                .id(UUID.randomUUID().toString())
                .issuer(issuer)
                .claim("tokenType", tokenType)
                .claim("roles", List.of("ROLE_USER"))
                .issuedAt(Date.from(Instant.now().minusSeconds(60)))
                .expiration(Date.from(exp));
        if (subject != null) {
            builder.subject(subject);
        }
        if (ver != null) {
            builder.claim("ver", ver);
        }
        return builder.signWith(key, Jwts.SIG.HS256).compact();
    }

    @Test
    void actuatorHealthIsPermittedWithoutAuthentication() throws Exception {
        MvcResult result = mockMvc.perform(get("/actuator/health")).andReturn();
        assertThat(result.getResponse().getStatus()).isNotIn(401, 403);
    }

    @Test
    void missingAndNonBearerAuthorizationHeadersReturn401Unauthorized() throws Exception {
        mockMvc.perform(get("/api/groups").header("X-Request-Id", "corr-missing"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.path").value("/api/groups"))
                .andExpect(jsonPath("$.correlationId").value("corr-missing"))
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.error").value("Unauthorized"))
                .andExpect(jsonPath("$.details").isArray());

        mockMvc.perform(get("/api/groups")
                        .header(HttpHeaders.AUTHORIZATION, "Basic dXNlcjpwYXNz"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void emptyMalformedAndWrongSignatureTokensReturn401InvalidToken() throws Exception {
        String uid = UUID.randomUUID().toString();
        Instant future = Instant.now().plusSeconds(600);

        mockMvc.perform(get("/api/groups")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer    "))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_TOKEN"));

        mockMvc.perform(get("/api/groups")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer not.a.valid.jwt"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_TOKEN"));

        String wrongSig = signToken(uid, ISSUER, "ACCESS", 1L, future, WRONG_KEY);
        mockMvc.perform(get("/api/groups")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + wrongSig))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_TOKEN"))
                .andExpect(jsonPath("$.message").value("Invalid authentication token."));
    }

    @Test
    void expiredTokenReturns401TokenExpired() throws Exception {
        String expired = signToken(
                UUID.randomUUID().toString(), ISSUER, "ACCESS", 1L,
                Instant.now().minusSeconds(120), TEST_KEY);

        MvcResult result = mockMvc.perform(get("/api/groups")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + expired))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("TOKEN_EXPIRED"))
                .andExpect(jsonPath("$.message").value("Access token has expired."))
                .andReturn();

        String body = result.getResponse().getContentAsString();
        assertThat(body).doesNotContain(TEST_SECRET, "Exception", "StackTrace");
    }

    @Test
    void wrongIssuerWrongTokenTypeInvalidSubAndInvalidVerReturn401InvalidToken() throws Exception {
        String uid = UUID.randomUUID().toString();
        Instant future = Instant.now().plusSeconds(600);

        List<String> invalidTokens = List.of(
                signToken(uid, "evil-issuer", "ACCESS", 1L, future, TEST_KEY),
                signToken(uid, ISSUER, "REFRESH", 1L, future, TEST_KEY),
                signToken(null, ISSUER, "ACCESS", 1L, future, TEST_KEY),
                signToken("   ", ISSUER, "ACCESS", 1L, future, TEST_KEY),
                signToken("not-a-uuid", ISSUER, "ACCESS", 1L, future, TEST_KEY),
                signToken(uid, ISSUER, "ACCESS", null, future, TEST_KEY),
                signToken(uid, ISSUER, "ACCESS", -1L, future, TEST_KEY),
                signToken(uid, ISSUER, "ACCESS", 1.5, future, TEST_KEY),
                signToken(uid, ISSUER, "ACCESS", 1.0, future, TEST_KEY),
                signToken(uid, ISSUER, "ACCESS", "1", future, TEST_KEY));

        for (String token : invalidTokens) {
            mockMvc.perform(get("/api/groups")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("INVALID_TOKEN"));
        }
    }

    @Test
    void revokedTokenVersionReturns401TokenRevoked() throws Exception {
        UUID uid = UUID.randomUUID();
        String token = signToken(uid.toString(), ISSUER, "ACCESS", 2L, Instant.now().plusSeconds(600), TEST_KEY);
        when(tokenVersionStore.validateTokenVersion(eq(uid), eq(2L)))
                .thenReturn(AccessTokenVersionStore.ValidationStatus.REVOKED);

        mockMvc.perform(get("/api/groups")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("TOKEN_REVOKED"))
                .andExpect(jsonPath("$.message").value("Access token has been revoked."));
    }

    @Test
    void redisOutageFailsClosedWith503AuthRevocationUnavailable() throws Exception {
        UUID uid = UUID.randomUUID();
        String token = signToken(uid.toString(), ISSUER, "ACCESS", 1L, Instant.now().plusSeconds(600), TEST_KEY);
        when(tokenVersionStore.validateTokenVersion(eq(uid), anyLong()))
                .thenReturn(AccessTokenVersionStore.ValidationStatus.UNAVAILABLE);

        mockMvc.perform(get("/api/groups")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("AUTH_REVOCATION_UNAVAILABLE"));
    }

    @Test
    void validTokenUsesJwtSubjectAndIgnoresSpoofedCreatedByUserId() throws Exception {
        UUID uid = UUID.randomUUID();
        UUID spoofed = UUID.randomUUID();
        String token = signToken(uid.toString(), ISSUER, "ACCESS", 3L, Instant.now().plusSeconds(600), TEST_KEY);
        when(tokenVersionStore.validateTokenVersion(eq(uid), eq(3L)))
                .thenReturn(AccessTokenVersionStore.ValidationStatus.VALID);

        mockMvc.perform(post("/api/groups")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Secure Group\",\"description\":\"d\",\"createdByUserId\":\"" + spoofed + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.createdByUserId").value(uid.toString()))
                .andExpect(jsonPath("$.members[0].userId").value(uid.toString()))
                .andExpect(jsonPath("$.members[0].role").value("OWNER"));
    }
}
