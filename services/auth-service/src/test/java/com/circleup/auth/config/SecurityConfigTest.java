package com.circleup.auth.config;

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

import java.util.List;

import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
class SecurityConfigTest {

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private JwtService jwtService;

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
				.andExpect(status().isOk());
	}

	@Test
	void protectedPathRejectsUnauthenticatedRequest() throws Exception {
		mockMvc.perform(get("/api/auth/protected-check"))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void protectedPathRejectsInvalidBearerToken() throws Exception {
		mockMvc.perform(get("/api/auth/protected-check")
						.header(HttpHeaders.AUTHORIZATION, "Bearer invalid.jwt.token"))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void protectedPathAuthenticatesValidBearerToken() throws Exception {
		String token = jwtService.generateAccessToken("user-123", List.of("ROLE_USER"));

		// No controller routes are registered yet, so passing security yields 404 rather than 401/403.
		mockMvc.perform(get("/api/auth/protected-check")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isNotFound());
	}
}
