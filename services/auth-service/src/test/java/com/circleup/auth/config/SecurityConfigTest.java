package com.circleup.auth.config;

import com.circleup.auth.model.AuthUser;
import com.circleup.auth.model.PlatformRole;
import com.circleup.auth.repository.AuthUserRepository;
import com.circleup.auth.security.CorrelationIdFilter;
import com.circleup.auth.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
class SecurityConfigTest {

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private JwtService jwtService;

	@Autowired
	private JwtProperties jwtProperties;

	@Autowired
	private AuthUserRepository authUserRepository;

	private MockMvc mockMvc;

	@BeforeEach
	void setUp() {
		mockMvc = MockMvcBuilders.webAppContextSetup(context)
				.apply(springSecurity())
				.build();
	}

	@Test
	void actuatorHealthIsAccessibleWithoutAuthentication() throws Exception {
		mockMvc.perform(get("/actuator/health"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("UP"))
				.andExpect(jsonPath("$.components").doesNotExist());
	}

	@Test
	void protectedPathRejectsUnauthenticatedRequestWithAdrErrorEnvelope() throws Exception {
		mockMvc.perform(get("/api/auth/protected-check")
						.header("X-Request-Id", "req-unauth-1"))
				.andExpect(status().isUnauthorized())
				.andExpect(header().string("X-Request-Id", "req-unauth-1"))
				.andExpect(jsonPath("$.timestamp").isNotEmpty())
				.andExpect(jsonPath("$.status").value(401))
				.andExpect(jsonPath("$.error").value("Unauthorized"))
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
				.andExpect(jsonPath("$.message").value("Authentication is required."))
				.andExpect(jsonPath("$.path").value("/api/auth/protected-check"))
				.andExpect(jsonPath("$.correlationId").value("req-unauth-1"));
	}

	@Test
	void protectedPathRejectsInvalidBearerTokenWithoutLeakingDetails() throws Exception {
		mockMvc.perform(get("/api/auth/protected-check")
						.header(HttpHeaders.AUTHORIZATION, "Bearer invalid.jwt.token"))
				.andExpect(status().isUnauthorized())
				.andExpect(header().exists("X-Request-Id"))
				.andExpect(jsonPath("$.status").value(401))
				.andExpect(jsonPath("$.error").value("Unauthorized"))
				.andExpect(jsonPath("$.code").value("INVALID_TOKEN"))
				.andExpect(jsonPath("$.message").value("Invalid authentication token."))
				.andExpect(jsonPath("$.correlationId").isNotEmpty())
				.andExpect(content().string(not(containsString("JwtException"))))
				.andExpect(content().string(not(containsString("invalid.jwt.token"))));
	}

	@Test
	void protectedPathRejectsExpiredBearerTokenWithTokenExpiredCode() throws Exception {
		Instant pastTime = Instant.now().minus(Duration.ofHours(1));
		JwtService expiredIssuer = new JwtService(jwtProperties, Clock.fixed(pastTime, ZoneOffset.UTC));
		String expiredToken = expiredIssuer.generateAccessToken("user-123", List.of("ROLE_USER"));

		mockMvc.perform(get("/api/auth/protected-check")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + expiredToken))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.status").value(401))
				.andExpect(jsonPath("$.code").value("TOKEN_EXPIRED"))
				.andExpect(jsonPath("$.message").value("Access token has expired."))
				.andExpect(content().string(not(containsString("ExpiredJwtException"))));
	}

	@Test
	void unsafeCorrelationIdHeaderIsSanitizedAndReplaced() throws Exception {
		assertNull(CorrelationIdFilter.sanitize("bad\r\ninjected-header"));
		assertNull(CorrelationIdFilter.sanitize("a".repeat(129)));
		assertEquals("req-ok_1", CorrelationIdFilter.sanitize("  req-ok_1 "));

		mockMvc.perform(get("/api/auth/protected-check")
						.header("X-Request-Id", "bad header <script>"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.correlationId").isNotEmpty())
				.andExpect(jsonPath("$.correlationId").value(not(containsString("<script>"))));
	}

	@Test
	void protectedPathAuthenticatesValidBearerToken() throws Exception {
		AuthUser user = authUserRepository.saveAndFlush(
				new AuthUser("sec.check." + System.nanoTime() + "@circleup.test", "$2a$10$hashhashhashhashhashhashhashhashhashhashhashhash", PlatformRole.ROLE_USER)
		);
		String token = jwtService.generateAccessToken(user.getId().toString(), List.of("ROLE_USER"), user.getTokenVersion());

		// No controller routes are registered yet, so passing security yields 404 rather than 401/403.
		mockMvc.perform(get("/api/auth/protected-check")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isNotFound());
	}
}
