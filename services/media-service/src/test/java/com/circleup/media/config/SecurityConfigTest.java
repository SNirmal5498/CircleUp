package com.circleup.media.config;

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
				.andExpect(jsonPath("$.timestamp").isNotEmpty())
				.andExpect(jsonPath("$.status").value(401))
				.andExpect(jsonPath("$.error").value("Unauthorized"))
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
				.andExpect(jsonPath("$.message").value("Authentication is required to access this resource."))
				.andExpect(jsonPath("$.path").value("/api/media/test-protected"))
				.andExpect(jsonPath("$.details").isArray())
				.andExpect(jsonPath("$.correlationId").value("req-401-missing"));
	}

	@Test
	void protectedPathWithMalformedBearerTokenReturnsJson401() throws Exception {
		mockMvc.perform(get("/api/media/test-protected")
						.header(HttpHeaders.AUTHORIZATION, "Bearer malformed.jwt.token"))
				.andExpect(status().isUnauthorized())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
				.andExpect(jsonPath("$.status").value(401))
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
				.andExpect(jsonPath("$.path").value("/api/media/test-protected"));
	}

	@Test
	void protectedPathWithEmptyBearerTokenReturnsJson401() throws Exception {
		mockMvc.perform(get("/api/media/test-protected")
						.header(HttpHeaders.AUTHORIZATION, "Bearer   "))
				.andExpect(status().isUnauthorized())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
				.andExpect(jsonPath("$.status").value(401))
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
	}

	@Test
	void protectedPathAuthenticatesValidJwtAndPreservesRolePrefix() throws Exception {
		String token = generateTestAccessToken(USER_UUID, List.of("ROLE_USER"));

		mockMvc.perform(get("/api/media/test-protected")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.subject").value(USER_UUID))
				.andExpect(jsonPath("$.authorities", hasItem("ROLE_USER")));
	}

	@Test
	void adminPathWithUserRoleReturnsJson403() throws Exception {
		String userToken = generateTestAccessToken(USER_UUID, List.of("ROLE_USER"));

		mockMvc.perform(get("/api/media/test-admin")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
						.header("X-Request-Id", "req-403-forbidden"))
				.andExpect(status().isForbidden())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
				.andExpect(jsonPath("$.timestamp").isNotEmpty())
				.andExpect(jsonPath("$.status").value(403))
				.andExpect(jsonPath("$.error").value("Forbidden"))
				.andExpect(jsonPath("$.code").value("FORBIDDEN"))
				.andExpect(jsonPath("$.message").value("You do not have permission to access this resource."))
				.andExpect(jsonPath("$.path").value("/api/media/test-admin"))
				.andExpect(jsonPath("$.details").isArray())
				.andExpect(jsonPath("$.correlationId").value("req-403-forbidden"));
	}

	@Test
	void adminPathWithAdminRoleReturns200() throws Exception {
		String adminToken = generateTestAccessToken(USER_UUID, List.of("ROLE_ADMIN"));

		mockMvc.perform(get("/api/media/test-admin")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("admin-ok"));
	}

	private String generateTestAccessToken(String subject, List<String> roles) {
		Instant now = Instant.now();
		SecretKey key = Keys.hmacShaKeyFor(jwtProperties.getSecret().getBytes(StandardCharsets.UTF_8));
		return Jwts.builder()
				.id(UUID.randomUUID().toString())
				.issuer(jwtProperties.getIssuer())
				.subject(subject)
				.claim("tokenType", "ACCESS")
				.claim("roles", roles)
				.issuedAt(Date.from(now))
				.expiration(Date.from(now.plus(Duration.ofMinutes(15))))
				.signWith(key, Jwts.SIG.HS256)
				.compact();
	}
}
