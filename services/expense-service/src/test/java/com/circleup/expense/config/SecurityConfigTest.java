package com.circleup.expense.config;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.WebApplicationContext;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.hasItem;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
class SecurityConfigTest {

	private static final String USER_UUID = "550e8400-e29b-41d4-a716-446655440000";

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private JwtProperties jwtProperties;

	@Autowired
	private StringRedisTemplate redisTemplate;

	private MockMvc mockMvc;

	@TestConfiguration
	static class TestSecurityEndpointsConfig {

		@RestController
		static class TestProtectedController {

			@GetMapping("/api/expenses/test-protected")
			Map<String, Object> protectedEndpoint(Authentication authentication) {
				return Map.of(
						"subject", authentication.getName(),
						"authorities", authentication.getAuthorities().stream()
								.map(Object::toString)
								.toList()
				);
			}

			@GetMapping("/api/expenses/test-admin")
			@PreAuthorize("hasRole('ADMIN')")
			Map<String, String> adminEndpoint() {
				return Map.of("status", "admin-ok");
			}
		}
	}

	@BeforeEach
	void setUp() {
		mockMvc = MockMvcBuilders.webAppContextSetup(context)
				.apply(springSecurity())
				.build();
		redisTemplate.delete("circleup:auth:tv:" + USER_UUID);
	}

	@Test
	void actuatorHealthIsAccessibleWithoutAuthentication() throws Exception {
		mockMvc.perform(get("/actuator/health"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("UP"));
	}

	@Test
	void missingAuthorizationHeaderReturnsJson401Unauthorized() throws Exception {
		mockMvc.perform(get("/api/expenses/test-protected")
						.header("X-Request-Id", "req-401-missing"))
				.andExpect(status().isUnauthorized())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
				.andExpect(jsonPath("$.status").value(401))
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
				.andExpect(jsonPath("$.correlationId").value("req-401-missing"));
	}

	@Test
	void invalidExpiredAndMissingVersionTokensReturnExpected401Codes() throws Exception {
		mockMvc.perform(get("/api/expenses/test-protected")
						.header(HttpHeaders.AUTHORIZATION, "Bearer   "))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("INVALID_TOKEN"));

		mockMvc.perform(get("/api/expenses/test-protected")
						.header(HttpHeaders.AUTHORIZATION, "Bearer malformed.jwt.token"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("INVALID_TOKEN"));

		String expired = generateTestToken(
				jwtProperties.getSecret(), jwtProperties.getIssuer(), USER_UUID, "ACCESS",
				List.of("ROLE_USER"), 1L, Instant.now().minus(Duration.ofMinutes(20)),
				Instant.now().minus(Duration.ofMinutes(5))
		);
		mockMvc.perform(get("/api/expenses/test-protected")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + expired))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("TOKEN_EXPIRED"));

		String missingVer = generateTestToken(
				jwtProperties.getSecret(), jwtProperties.getIssuer(), USER_UUID, "ACCESS",
				List.of("ROLE_USER"), null, Instant.now(), Instant.now().plus(Duration.ofMinutes(15))
		);
		mockMvc.perform(get("/api/expenses/test-protected")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + missingVer))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("INVALID_TOKEN"));
	}

	@Test
	void revokedMissingOrDisabledRedisTokenVersionReturns401TokenRevoked() throws Exception {
		String tokenV2 = generateTestToken(
				jwtProperties.getSecret(), jwtProperties.getIssuer(), USER_UUID, "ACCESS",
				List.of("ROLE_USER"), 2L, Instant.now(), Instant.now().plus(Duration.ofMinutes(15))
		);

		// Absent key in Redis must fail closed as TOKEN_REVOKED (no Auth DB fallback)
		mockMvc.perform(get("/api/expenses/test-protected")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenV2))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("TOKEN_REVOKED"));

		// Mismatched version in Redis
		redisTemplate.opsForValue().set("circleup:auth:tv:" + USER_UUID, "3");
		mockMvc.perform(get("/api/expenses/test-protected")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenV2))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("TOKEN_REVOKED"));

		// Disabled account marker in Redis
		redisTemplate.opsForValue().set("circleup:auth:tv:" + USER_UUID, "DISABLED");
		mockMvc.perform(get("/api/expenses/test-protected")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenV2))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("TOKEN_REVOKED"));
	}

	@Test
	void validJwtWithMatchingRedisVersionAuthenticatesAndEnforcesRoles() throws Exception {
		redisTemplate.opsForValue().set("circleup:auth:tv:" + USER_UUID, "2");

		String userToken = generateTestToken(
				jwtProperties.getSecret(), jwtProperties.getIssuer(), USER_UUID, "ACCESS",
				List.of("ROLE_USER"), 2L, Instant.now(), Instant.now().plus(Duration.ofMinutes(15))
		);
		mockMvc.perform(get("/api/expenses/test-protected")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
						.header("X-User-Id", UUID.randomUUID().toString()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.subject").value(USER_UUID))
				.andExpect(jsonPath("$.authorities", hasItem("ROLE_USER")));

		mockMvc.perform(get("/api/expenses/test-admin")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
						.header("X-Request-Id", "req-403"))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.status").value(403))
				.andExpect(jsonPath("$.code").value("FORBIDDEN"))
				.andExpect(jsonPath("$.correlationId").value("req-403"));

		String adminToken = generateTestToken(
				jwtProperties.getSecret(), jwtProperties.getIssuer(), USER_UUID, "ACCESS",
				List.of("ROLE_ADMIN"), 2L, Instant.now(), Instant.now().plus(Duration.ofMinutes(15))
		);
		mockMvc.perform(get("/api/expenses/test-admin")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("admin-ok"));
	}

	private String generateTestToken(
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
				.subject(subject)
				.claim("tokenType", tokenType)
				.claim("roles", roles)
				.issuedAt(Date.from(issuedAt))
				.expiration(Date.from(expiresAt))
				.signWith(key, Jwts.SIG.HS256);
		if (tokenVersion != null) {
			builder.claim("ver", tokenVersion);
		}
		return builder.compact();
	}
}
