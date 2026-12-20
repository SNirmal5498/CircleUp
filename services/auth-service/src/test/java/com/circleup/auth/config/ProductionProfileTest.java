package com.circleup.auth.config;

import com.circleup.auth.model.AuthUser;
import com.circleup.auth.model.PlatformRole;
import com.circleup.auth.repository.AuthUserRepository;
import com.circleup.auth.security.JwtService;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import javax.sql.DataSource;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
		"circleup.refresh-token.allowed-origins=https://app.circleup.example,https://admin.circleup.example",
		"circleup.email-verification.verification-base-url=https://app.circleup.example/verify-email",
		"circleup.password-reset.reset-base-url=https://app.circleup.example/reset-password",
		"circleup.email-outbox.encryption-key=circleup-prod-test-outbox-encryption-key-min-32-bytes",
		"spring.data.redis.ssl.enabled=false"
})
@ActiveProfiles({"prod", "test"})
@Transactional
class ProductionProfileTest {

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private JwtService jwtService;

	@Autowired
	private DataSource dataSource;

	@Autowired
	private Environment environment;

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
	void swaggerAndOpenApiAreDisabledInProductionProfile() throws Exception {
		mockMvc.perform(get("/v3/api-docs"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

		mockMvc.perform(get("/swagger-ui/index.html"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

		AuthUser user = authUserRepository.saveAndFlush(
				new AuthUser("prod.docs." + System.nanoTime() + "@circleup.test", "$2a$10$hashhashhashhashhashhashhashhashhashhashhashhash", PlatformRole.ROLE_USER)
		);
		String token = jwtService.generateAccessToken(user.getId().toString(), List.of("ROLE_USER"), user.getTokenVersion());

		mockMvc.perform(get("/v3/api-docs")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isNotFound());

		mockMvc.perform(get("/swagger-ui/index.html")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isNotFound());
	}

	@Test
	void actuatorExposesOnlyMinimalHealthWithoutDetailsInProductionProfile() throws Exception {
		mockMvc.perform(get("/actuator/health"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("UP"))
				.andExpect(jsonPath("$.components").doesNotExist());

		AuthUser user = authUserRepository.saveAndFlush(
				new AuthUser("prod.docs." + System.nanoTime() + "@circleup.test", "$2a$10$hashhashhashhashhashhashhashhashhashhashhashhash", PlatformRole.ROLE_USER)
		);
		String token = jwtService.generateAccessToken(user.getId().toString(), List.of("ROLE_USER"), user.getTokenVersion());
		mockMvc.perform(get("/actuator/info")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isNotFound());
	}

	@Test
	void authEndpointsAndJwtVerificationRemainFunctionalInProductionProfile() throws Exception {
		String registerBody = """
				{
				  "email": "prod-user@circleup.local",
				  "password": "StrongPass123!"
				}
				""";

		mockMvc.perform(post("/api/auth/register")
						.contentType(MediaType.APPLICATION_JSON)
						.content(registerBody))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.accessToken").isNotEmpty());

		AuthUser registered = authUserRepository.findByEmailIgnoreCase("prod-user@circleup.local").orElseThrow();
		String registeredId = registered.getId().toString();
		String token = jwtService.generateAccessToken(registeredId, List.of("ROLE_USER"), registered.getTokenVersion());
		mockMvc.perform(get("/api/auth/me")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(registeredId))
				.andExpect(jsonPath("$.roles[0]").value("ROLE_USER"));
	}

	@Test
	void hikariPoolIsBoundedForSharedPostgresArchitecture() {
		HikariDataSource hikari = assertInstanceOf(HikariDataSource.class, dataSource);
		assertEquals(5, hikari.getMaximumPoolSize());
		assertEquals(1, hikari.getMinimumIdle());
		assertEquals(10000L, hikari.getConnectionTimeout());
		assertEquals(180000L, hikari.getIdleTimeout());
		assertEquals(300000L, hikari.getMaxLifetime());
		assertEquals(60000L, hikari.getKeepaliveTime());
	}

	@Test
	void productionErrorSafetyPropertiesAndJsonErrorResponsesAreActive() throws Exception {
		assertEquals("never", environment.getProperty("server.error.include-stacktrace"));
		assertEquals("never", environment.getProperty("server.error.include-message"));
		assertEquals("false", environment.getProperty("server.error.include-exception"));
		assertEquals("never", environment.getProperty("server.error.include-binding-errors"));
		assertEquals("false", environment.getProperty("springdoc.api-docs.enabled"));
		assertEquals("false", environment.getProperty("springdoc.swagger-ui.enabled"));

		mockMvc.perform(post("/api/auth/login")
						.header("X-Request-Id", "req-prod-400")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
				.andExpect(jsonPath("$.correlationId").value("req-prod-400"));
	}
}
