package com.circleup.media.config;

import com.circleup.media.security.AccessTokenVersionStore;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;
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

	@MockitoBean
	private AccessTokenVersionStore tokenVersionStore;

	private MockMvc mockMvc;

	@TestConfiguration
	static class TestSecurityEndpointsConfig {

		@RestController
		static class TestProtectedController {

			@GetMapping("/api/media/test-protected")
			Map<String, Object> protectedEndpoint(Authentication authentication) {
				return Map.of(
						"subject", authentication.getName(),
						"authorities", authentication.getAuthorities().stream()
								.map(Object::toString)
								.toList()
				);
			}

			@GetMapping("/api/media/test-admin")
			@PreAuthorize("hasRole('ADMIN')")
			Map<String, String> adminEndpoint() {
				return Map.of("status", "admin-ok");
			}
		}
	}

	@BeforeEach
	void setUp() {
		reset(tokenVersionStore);
		when(tokenVersionStore.validateTokenVersion(any(UUID.class), anyLong()))
				.thenReturn(AccessTokenVersionStore.ValidationStatus.VALID);
		mockMvc = MockMvcBuilders.webAppContextSetup(context)
				.apply(springSecurity())
				.build();
	}

	@Test
	void actuatorHealthIsAccessibleWithoutAuthentication() throws Exception {
		mockMvc.perform(get("/actuator/health"))
				.andExpect(status().isOk());
	}

	@Test
	void protectedPathWithoutAuthorizationHeaderReturnsJson401() throws Exception {
		mockMvc.perform(get("/api/media/test-protected")
						.header("X-Request-Id", "req-401-missing"))
				.andExpect(status().isUnauthorized())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
				.andExpect(jsonPath("$.status").value(401))
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
				.andExpect(jsonPath("$.correlationId").value("req-401-missing"));
	}

	@Test
	void protectedPathWithMalformedEmptyExpiredAndFractionalVerTokensReturns401() throws Exception {
		mockMvc.perform(get("/api/media/test-protected")
						.header(HttpHeaders.AUTHORIZATION, "Bearer malformed.jwt.token"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("INVALID_TOKEN"));

		mockMvc.perform(get("/api/media/test-protected")
						.header(HttpHeaders.AUTHORIZATION, "Bearer   "))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("INVALID_TOKEN"));

		String expired = generateTestAccessToken(USER_UUID, List.of("ROLE_USER"), 1L,
				Instant.now().minus(Duration.ofMinutes(20)), Instant.now().minus(Duration.ofMinutes(5)));
		mockMvc.perform(get("/api/media/test-protected")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + expired))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("TOKEN_EXPIRED"));

		String fractionalVer = generateTestAccessToken(USER_UUID, List.of("ROLE_USER"), 1.5,
				Instant.now(), Instant.now().plus(Duration.ofMinutes(15)));
		mockMvc.perform(get("/api/media/test-protected")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + fractionalVer))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("INVALID_TOKEN"));
	}

	@Test
	void revokedTokenAndRedisOutageFailClosed() throws Exception {
		String token = generateTestAccessToken(USER_UUID, List.of("ROLE_USER"), 2L,
				Instant.now(), Instant.now().plus(Duration.ofMinutes(15)));

		when(tokenVersionStore.validateTokenVersion(UUID.fromString(USER_UUID), 2L))
				.thenReturn(AccessTokenVersionStore.ValidationStatus.REVOKED);
		mockMvc.perform(get("/api/media/test-protected")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("TOKEN_REVOKED"));

		when(tokenVersionStore.validateTokenVersion(UUID.fromString(USER_UUID), 2L))
				.thenReturn(AccessTokenVersionStore.ValidationStatus.UNAVAILABLE);
		mockMvc.perform(get("/api/media/test-protected")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.code").value("AUTH_REVOCATION_UNAVAILABLE"));
	}

	@Test
	void protectedPathAuthenticatesValidJwtAndIgnoresSpoofedXUserId() throws Exception {
		String token = generateTestAccessToken(USER_UUID, List.of("ROLE_USER"), 1L,
				Instant.now(), Instant.now().plus(Duration.ofMinutes(15)));

		mockMvc.perform(get("/api/media/test-protected")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.header("X-User-Id", UUID.randomUUID().toString()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.subject").value(USER_UUID))
				.andExpect(jsonPath("$.authorities", hasItem("ROLE_USER")));
	}

	@Test
	void adminPathWithUserRoleReturnsJson403AndAdminRoleReturns200() throws Exception {
		String userToken = generateTestAccessToken(USER_UUID, List.of("ROLE_USER"), 1L,
				Instant.now(), Instant.now().plus(Duration.ofMinutes(15)));
		mockMvc.perform(get("/api/media/test-admin")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
						.header("X-Request-Id", "req-403-forbidden"))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"))
				.andExpect(jsonPath("$.correlationId").value("req-403-forbidden"));

		String adminToken = generateTestAccessToken(USER_UUID, List.of("ROLE_ADMIN"), 1L,
				Instant.now(), Instant.now().plus(Duration.ofMinutes(15)));
		mockMvc.perform(get("/api/media/test-admin")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("admin-ok"));
	}

	private String generateTestAccessToken(
			String subject,
			List<String> roles,
			Object tokenVersion,
			Instant issuedAt,
			Instant expiresAt
	) {
		SecretKey key = Keys.hmacShaKeyFor(jwtProperties.getSecret().getBytes(StandardCharsets.UTF_8));
		var builder = Jwts.builder()
				.id(UUID.randomUUID().toString())
				.issuer(jwtProperties.getIssuer())
				.subject(subject)
				.claim("tokenType", "ACCESS")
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
