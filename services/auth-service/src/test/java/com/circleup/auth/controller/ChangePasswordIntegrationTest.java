package com.circleup.auth.controller;

import com.circleup.auth.model.AuthUser;
import com.circleup.auth.repository.AuthUserRepository;
import com.circleup.auth.security.JwtService;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class ChangePasswordIntegrationTest {

	private static final String REFRESH_COOKIE_NAME = "circleup_refresh_token";
	private static final String ALLOWED_ORIGIN = "http://localhost:5173";

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private AuthUserRepository authUserRepository;

	@Autowired
	private PasswordEncoder passwordEncoder;

	@Autowired
	private JwtService jwtService;

	@Autowired
	private ObjectMapper objectMapper;

	private MockMvc mockMvc;

	@BeforeEach
	void setUp() {
		mockMvc = MockMvcBuilders.webAppContextSetup(context)
				.apply(springSecurity())
				.build();
	}

	@Test
	void changePasswordUpdatesHashRevokesAllRefreshFamiliesAndClearsCookie() throws Exception {
		String email = "cp.success@circleup.test";
		String oldPassword = "OldPassword123!";
		String newPassword = "NewPassword456!";

		MvcResult registerResult = registerUser(email, oldPassword);
		String accessToken = extractAccessToken(registerResult);
		Cookie firstSessionCookie = extractCookie(registerResult);
		AuthUser before = authUserRepository.findByEmailIgnoreCase(email).orElseThrow();
		String originalHash = before.getPasswordHash();

		// Create a second independent refresh-token family for the same user.
		MvcResult secondLogin = loginUser(email, oldPassword);
		Cookie secondSessionCookie = extractCookie(secondLogin);

		MvcResult changeResult = mockMvc.perform(post("/api/auth/change-password")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.header(HttpHeaders.ORIGIN, ALLOWED_ORIGIN)
						.cookie(firstSessionCookie)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"currentPassword":"%s","newPassword":"%s"}
								""".formatted(oldPassword, newPassword)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.message").value("Password changed successfully. Please sign in again."))
				.andExpect(content().string(not(containsString(oldPassword))))
				.andExpect(content().string(not(containsString(newPassword))))
				.andReturn();

		assertThat(changeResult.getResponse().getHeader(HttpHeaders.SET_COOKIE)).contains("Max-Age=0");

		AuthUser after = authUserRepository.findByEmailIgnoreCase(email).orElseThrow();
		assertThat(after.getPasswordHash()).isNotEqualTo(originalHash);
		assertThat(passwordEncoder.matches(newPassword, after.getPasswordHash())).isTrue();
		assertThat(passwordEncoder.matches(oldPassword, after.getPasswordHash())).isFalse();

		// Both active refresh-token families must now be revoked.
		mockMvc.perform(post("/api/auth/refresh")
						.header(HttpHeaders.ORIGIN, ALLOWED_ORIGIN)
						.cookie(firstSessionCookie))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("INVALID_REFRESH_TOKEN"));

		mockMvc.perform(post("/api/auth/refresh")
						.header(HttpHeaders.ORIGIN, ALLOWED_ORIGIN)
						.cookie(secondSessionCookie))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("INVALID_REFRESH_TOKEN"));

		// Old password no longer logs in; new password succeeds.
		mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"email":"%s","password":"%s"}
								""".formatted(email, oldPassword)))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));

		mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"email":"%s","password":"%s"}
								""".formatted(email, newPassword)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.accessToken").isNotEmpty());
	}

	@Test
	void incorrectCurrentPasswordReturns401AndKeepsRefreshTokensValid() throws Exception {
		String email = "cp.wrong@circleup.test";
		String oldPassword = "OldPassword123!";
		MvcResult registerResult = registerUser(email, oldPassword);
		String accessToken = extractAccessToken(registerResult);
		Cookie cookie = extractCookie(registerResult);

		mockMvc.perform(post("/api/auth/change-password")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.header(HttpHeaders.ORIGIN, ALLOWED_ORIGIN)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"currentPassword":"WrongPassword123!","newPassword":"NewPassword456!"}
								"""))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"))
				.andExpect(content().string(not(containsString("WrongPassword123!"))))
				.andExpect(content().string(not(containsString("NewPassword456!"))));

		// Refresh token must remain valid after failed password change.
		mockMvc.perform(post("/api/auth/refresh")
						.header(HttpHeaders.ORIGIN, ALLOWED_ORIGIN)
						.cookie(cookie))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.accessToken").isNotEmpty());
	}

	@Test
	void samePasswordAsCurrentReturns400AndKeepsRefreshTokensValid() throws Exception {
		String email = "cp.same@circleup.test";
		String password = "SamePassword123!";
		MvcResult registerResult = registerUser(email, password);
		String accessToken = extractAccessToken(registerResult);
		Cookie cookie = extractCookie(registerResult);

		mockMvc.perform(post("/api/auth/change-password")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.header(HttpHeaders.ORIGIN, ALLOWED_ORIGIN)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"currentPassword":"%s","newPassword":"%s"}
								""".formatted(password, password)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("SAME_AS_CURRENT_PASSWORD"))
				.andExpect(content().string(not(containsString(password))));

		mockMvc.perform(post("/api/auth/refresh")
						.header(HttpHeaders.ORIGIN, ALLOWED_ORIGIN)
						.cookie(cookie))
				.andExpect(status().isOk());
	}

	@Test
	void validationRejectsMissingShortAndOversizedUtf8Passwords() throws Exception {
		MvcResult registerResult = registerUser("cp.val@circleup.test", "OldPassword123!");
		String accessToken = extractAccessToken(registerResult);

		mockMvc.perform(post("/api/auth/change-password")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"newPassword":"NewPassword456!"}
								"""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

		mockMvc.perform(post("/api/auth/change-password")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"currentPassword":"OldPassword123!"}
								"""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

		mockMvc.perform(post("/api/auth/change-password")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"currentPassword":"OldPassword123!","newPassword":"short"}
								"""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

		String multibytePassword = "é".repeat(37); // 37 chars, 74 UTF-8 bytes
		mockMvc.perform(post("/api/auth/change-password")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"currentPassword":"OldPassword123!","newPassword":"%s"}
								""".formatted(multibytePassword)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
	}

	@Test
	void anonymousRequestReceives401() throws Exception {
		mockMvc.perform(post("/api/auth/change-password")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"currentPassword":"OldPassword123!","newPassword":"NewPassword456!"}
								"""))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
	}

	@Test
	void authenticatedRequestForNonexistentUserReturns401() throws Exception {
		String ghostJwt = jwtService.generateAccessToken(UUID.randomUUID().toString(), List.of("ROLE_USER"));

		mockMvc.perform(post("/api/auth/change-password")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ghostJwt)
						.header(HttpHeaders.ORIGIN, ALLOWED_ORIGIN)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"currentPassword":"OldPassword123!","newPassword":"NewPassword456!"}
								"""))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("TOKEN_REVOKED"));
	}

	@Test
	void disallowedOriginReturns403() throws Exception {
		MvcResult registerResult = registerUser("cp.origin@circleup.test", "OldPassword123!");
		String accessToken = extractAccessToken(registerResult);

		mockMvc.perform(post("/api/auth/change-password")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.header(HttpHeaders.ORIGIN, "https://evil.example")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"currentPassword":"OldPassword123!","newPassword":"NewPassword456!"}
								"""))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN_ORIGIN"));
	}

	private MvcResult registerUser(String email, String password) throws Exception {
		return mockMvc.perform(post("/api/auth/register")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"email":"%s","password":"%s"}
								""".formatted(email, password)))
				.andExpect(status().isCreated())
				.andReturn();
	}

	private MvcResult loginUser(String email, String password) throws Exception {
		return mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"email":"%s","password":"%s"}
								""".formatted(email, password)))
				.andExpect(status().isOk())
				.andReturn();
	}

	private String extractAccessToken(MvcResult result) throws Exception {
		JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString());
		return root.get("accessToken").asString();
	}

	private static Cookie extractCookie(MvcResult result) {
		List<String> setCookies = result.getResponse().getHeaders(HttpHeaders.SET_COOKIE);
		for (String header : setCookies) {
			if (header.startsWith(REFRESH_COOKIE_NAME + "=")) {
				String valuePart = header.substring((REFRESH_COOKIE_NAME + "=").length());
				int semi = valuePart.indexOf(';');
				String rawValue = semi >= 0 ? valuePart.substring(0, semi) : valuePart;
				return new Cookie(REFRESH_COOKIE_NAME, rawValue);
			}
		}
		return null;
	}
}
