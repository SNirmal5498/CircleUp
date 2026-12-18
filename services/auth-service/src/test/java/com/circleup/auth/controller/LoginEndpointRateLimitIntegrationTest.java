package com.circleup.auth.controller;

import com.circleup.auth.model.AuthUser;
import com.circleup.auth.model.PlatformRole;
import com.circleup.auth.repository.AuthUserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
		"circleup.rate-limit.key-prefix=circleup:test:login-rl",
		"circleup.rate-limit.login.max-requests=3",
		"circleup.rate-limit.login.window=1s",
		"circleup.rate-limit.brute-force.max-failed-attempts=20"
})
@ActiveProfiles("test")
@Transactional
class LoginEndpointRateLimitIntegrationTest {

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private AuthUserRepository authUserRepository;

	@Autowired
	private PasswordEncoder passwordEncoder;

	private MockMvc mockMvc;

	@BeforeEach
	void setUp() {
		mockMvc = MockMvcBuilders.webAppContextSetup(context)
				.apply(springSecurity())
				.build();
	}

	@Test
	void loginEndpointEnforcesPerIpRateLimitAndRecoversAfterWindow() throws Exception {
		authUserRepository.saveAndFlush(new AuthUser(
				"ratelimit@circleup.local",
				passwordEncoder.encode("StrongPass123!"),
				PlatformRole.ROLE_USER
		));

		String loginBody = """
				{
				  "email": "ratelimit@circleup.local",
				  "password": "StrongPass123!"
				}
				""";

		for (int i = 0; i < 3; i++) {
			mockMvc.perform(post("/api/auth/login")
							.contentType(MediaType.APPLICATION_JSON)
							.content(loginBody))
					.andExpect(status().isOk());
		}

		mockMvc.perform(post("/api/auth/login")
						.header("X-Request-Id", "req-login-429")
						.contentType(MediaType.APPLICATION_JSON)
						.content(loginBody))
				.andExpect(status().isTooManyRequests())
				.andExpect(header().exists(HttpHeaders.RETRY_AFTER))
				.andExpect(jsonPath("$.status").value(429))
				.andExpect(jsonPath("$.error").value("Too Many Requests"))
				.andExpect(jsonPath("$.code").value("RATE_LIMIT_EXCEEDED"))
				.andExpect(jsonPath("$.message").value("Too many requests. Please try again later."))
				.andExpect(jsonPath("$.path").value("/api/auth/login"))
				.andExpect(jsonPath("$.correlationId").value("req-login-429"));

		Thread.sleep(1150L);

		mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content(loginBody))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.accessToken").isNotEmpty());
	}
}
