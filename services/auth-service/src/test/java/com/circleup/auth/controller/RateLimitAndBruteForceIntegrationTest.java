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

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
		"circleup.rate-limit.key-prefix=circleup:test:rl-bf",
		"circleup.rate-limit.register.max-requests=3",
		"circleup.rate-limit.register.window=1s",
		"circleup.rate-limit.login.max-requests=50",
		"circleup.rate-limit.login.window=10s",
		"circleup.rate-limit.brute-force.max-failed-attempts=3",
		"circleup.rate-limit.brute-force.failure-window=10s",
		"circleup.rate-limit.brute-force.cooldown=1s"
})
@ActiveProfiles("test")
@Transactional
class RateLimitAndBruteForceIntegrationTest {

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
	void registerRateLimitAllowsWithinLimitRejectsExcessAndRecoversAfterWindow() throws Exception {
		for (int i = 1; i <= 3; i++) {
			String body = """
					{
					  "email": "reg-%d@circleup.local",
					  "password": "StrongPass123!"
					}
					""".formatted(i);
			mockMvc.perform(post("/api/auth/register")
							.contentType(MediaType.APPLICATION_JSON)
							.content(body))
					.andExpect(status().isCreated());
		}

		String blockedBody = """
				{
				  "email": "reg-4@circleup.local",
				  "password": "StrongPass123!"
				}
				""";
		mockMvc.perform(post("/api/auth/register")
						.header("X-Request-Id", "req-reg-429")
						.contentType(MediaType.APPLICATION_JSON)
						.content(blockedBody))
				.andExpect(status().isTooManyRequests())
				.andExpect(header().exists(HttpHeaders.RETRY_AFTER))
				.andExpect(jsonPath("$.timestamp").isNotEmpty())
				.andExpect(jsonPath("$.status").value(429))
				.andExpect(jsonPath("$.error").value("Too Many Requests"))
				.andExpect(jsonPath("$.code").value("RATE_LIMIT_EXCEEDED"))
				.andExpect(jsonPath("$.message").value("Too many requests. Please try again later."))
				.andExpect(jsonPath("$.path").value("/api/auth/register"))
				.andExpect(jsonPath("$.correlationId").value("req-reg-429"))
				.andExpect(content().string(not(containsString("StrongPass123!"))));

		Thread.sleep(1150L);

		String afterWindowBody = """
				{
				  "email": "reg-5@circleup.local",
				  "password": "StrongPass123!"
				}
				""";
		mockMvc.perform(post("/api/auth/register")
						.contentType(MediaType.APPLICATION_JSON)
						.content(afterWindowBody))
				.andExpect(status().isCreated());
	}

	@Test
	void repeatedFailedLoginsTriggerCooldownAndSuccessfulLoginWorksAfterCooldown() throws Exception {
		authUserRepository.saveAndFlush(new AuthUser(
				"victim@circleup.local",
				passwordEncoder.encode("CorrectPass123!"),
				PlatformRole.ROLE_USER
		));
		authUserRepository.saveAndFlush(new AuthUser(
				"legit@circleup.local",
				passwordEncoder.encode("CorrectPass123!"),
				PlatformRole.ROLE_USER
		));

		String badLogin = """
				{
				  "email": "victim@circleup.local",
				  "password": "WrongPassword!"
				}
				""";
		for (int i = 0; i < 3; i++) {
			mockMvc.perform(post("/api/auth/login")
							.contentType(MediaType.APPLICATION_JSON)
							.content(badLogin))
					.andExpect(status().isUnauthorized())
					.andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
		}

		String validVictimLogin = """
				{
				  "email": "victim@circleup.local",
				  "password": "CorrectPass123!"
				}
				""";
		mockMvc.perform(post("/api/auth/login")
						.header("X-Request-Id", "req-bf-429")
						.contentType(MediaType.APPLICATION_JSON)
						.content(validVictimLogin))
				.andExpect(status().isTooManyRequests())
				.andExpect(header().exists(HttpHeaders.RETRY_AFTER))
				.andExpect(jsonPath("$.timestamp").isNotEmpty())
				.andExpect(jsonPath("$.status").value(429))
				.andExpect(jsonPath("$.error").value("Too Many Requests"))
				.andExpect(jsonPath("$.code").value("LOGIN_ATTEMPTS_EXCEEDED"))
				.andExpect(jsonPath("$.message").value("Too many failed login attempts. Please try again later."))
				.andExpect(jsonPath("$.path").value("/api/auth/login"))
				.andExpect(jsonPath("$.correlationId").value("req-bf-429"))
				.andExpect(content().string(not(containsString("CorrectPass123!"))))
				.andExpect(content().string(not(containsString("victim@circleup.local"))));

		// Another user can still authenticate normally
		String legitLogin = """
				{
				  "email": "legit@circleup.local",
				  "password": "CorrectPass123!"
				}
				""";
		mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content(legitLogin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.accessToken").isNotEmpty());

		// After cooldown elapses, the victim account can log in normally
		Thread.sleep(1150L);

		mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content(validVictimLogin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.accessToken").isNotEmpty())
				.andExpect(jsonPath("$.tokenType").value("Bearer"));
	}
}
