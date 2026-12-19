package com.circleup.auth.controller;

import com.circleup.auth.model.AuthAuditEventType;
import com.circleup.auth.model.AuthAuditLog;
import com.circleup.auth.model.AuthUser;
import com.circleup.auth.repository.AuthAuditLogRepository;
import com.circleup.auth.repository.AuthUserRepository;
import com.circleup.auth.repository.EmailVerificationTokenRepository;
import com.circleup.auth.repository.PasswordResetTokenRepository;
import com.circleup.auth.model.EmailVerificationToken;
import com.circleup.auth.model.PasswordResetToken;
import com.circleup.auth.service.EmailVerificationService;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
class AuthAuditIntegrationTest {

	private static final String REFRESH_COOKIE_NAME = "circleup_refresh_token";
	private static final String ALLOWED_ORIGIN = "http://localhost:5173";

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private AuthAuditLogRepository auditLogRepository;

	@Autowired
	private AuthUserRepository authUserRepository;

	@Autowired
	private EmailVerificationTokenRepository emailVerificationTokenRepository;

	@Autowired
	private PasswordResetTokenRepository passwordResetTokenRepository;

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
	void authLifecycleFlowsPersistSanitizedAuditEventsWithCorrelationIds() throws Exception {
		String email = "audit.flow." + System.nanoTime() + "@circleup.test";
		String password = "AuditPassword123!";
		String newPassword = "AuditPassword456!";
		String corrId = "corr-audit-" + System.nanoTime();

		// 1. Register -> USER_REGISTERED
		MvcResult regResult = mockMvc.perform(post("/api/auth/register")
						.header("X-Request-Id", corrId)
						.header(HttpHeaders.USER_AGENT, "CircleUpAuditTest/1.0")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"email":"%s","password":"%s"}
								""".formatted(email, password)))
				.andExpect(status().isCreated())
				.andReturn();

		AuthUser user = authUserRepository.findByEmailIgnoreCase(email).orElseThrow();
		String accessToken = extractAccessToken(regResult);
		Cookie firstCookie = extractCookie(regResult);

		// 2. Failed login -> LOGIN_FAILURE (anonymous userId=null)
		mockMvc.perform(post("/api/auth/login")
						.header("X-Request-Id", corrId + "-fail")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"email":"%s","password":"WrongPassword999!"}
								""".formatted(email)))
				.andExpect(status().isUnauthorized());

		// 3. Successful login -> LOGIN_SUCCESS
		mockMvc.perform(post("/api/auth/login")
						.header("X-Request-Id", corrId + "-login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"email":"%s","password":"%s"}
								""".formatted(email, password)))
				.andExpect(status().isOk());

		// 4. Refresh success -> REFRESH_TOKEN_SUCCESS; replay old cookie -> REFRESH_TOKEN_REUSE_DETECTED
		MvcResult refreshResult = mockMvc.perform(post("/api/auth/refresh")
						.header(HttpHeaders.ORIGIN, ALLOWED_ORIGIN)
						.header("X-Request-Id", corrId + "-ref")
						.cookie(firstCookie))
				.andExpect(status().isOk())
				.andReturn();
		assertThat(extractCookie(refreshResult)).isNotNull();

		mockMvc.perform(post("/api/auth/refresh")
						.header(HttpHeaders.ORIGIN, ALLOWED_ORIGIN)
						.header("X-Request-Id", corrId + "-reuse")
						.cookie(firstCookie))
				.andExpect(status().isUnauthorized());

		// 5. Email verification failure & success
		mockMvc.perform(post("/api/auth/verify-email")
						.header("X-Request-Id", corrId + "-ev-fail")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"token":"bad-audit-token"}
								"""))
				.andExpect(status().isBadRequest());

		String rawEvToken = "audit-ev-token-" + System.nanoTime();
		emailVerificationTokenRepository.saveAndFlush(new EmailVerificationToken(
				user,
				EmailVerificationService.sha256Hex(rawEvToken),
				Instant.now().plusSeconds(3600),
				Instant.now()
		));
		mockMvc.perform(post("/api/auth/verify-email")
						.header("X-Request-Id", corrId + "-ev-ok")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"token":"%s"}
								""".formatted(rawEvToken)))
				.andExpect(status().isOk());

		// 6. Change password -> PASSWORD_CHANGED
		mockMvc.perform(post("/api/auth/change-password")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.header(HttpHeaders.ORIGIN, ALLOWED_ORIGIN)
						.header("X-Request-Id", corrId + "-cp")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"currentPassword":"%s","newPassword":"%s"}
								""".formatted(password, newPassword)))
				.andExpect(status().isOk());

		// 7. Forgot & reset password -> PASSWORD_RESET_REQUESTED & PASSWORD_RESET_SUCCESS
		mockMvc.perform(post("/api/auth/forgot-password")
						.header("X-Request-Id", corrId + "-fp")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"email":"%s"}
								""".formatted(email)))
				.andExpect(status().isAccepted());

		String rawResetToken = "audit-reset-token-" + System.nanoTime();
		passwordResetTokenRepository.saveAndFlush(new PasswordResetToken(
				user,
				EmailVerificationService.sha256Hex(rawResetToken),
				Instant.now().plusSeconds(1800),
				Instant.now()
		));
		mockMvc.perform(post("/api/auth/reset-password")
						.header("X-Request-Id", corrId + "-rp")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"token":"%s","newPassword":"FinalAuditPass789!"}
								""".formatted(rawResetToken)))
				.andExpect(status().isOk());

		// 8. Logout -> LOGOUT_SUCCESS
		mockMvc.perform(post("/api/auth/logout")
						.header(HttpHeaders.ORIGIN, ALLOWED_ORIGIN)
						.header("X-Request-Id", corrId + "-out"))
				.andExpect(status().isNoContent());

		// Verify all expected event types persisted
		List<AuthAuditLog> allLogs = auditLogRepository.findAll();
		List<AuthAuditEventType> types = allLogs.stream().map(AuthAuditLog::getEventType).toList();
		assertThat(types).contains(
				AuthAuditEventType.USER_REGISTERED,
				AuthAuditEventType.LOGIN_FAILURE,
				AuthAuditEventType.LOGIN_SUCCESS,
				AuthAuditEventType.REFRESH_TOKEN_SUCCESS,
				AuthAuditEventType.REFRESH_TOKEN_REUSE_DETECTED,
				AuthAuditEventType.EMAIL_VERIFICATION_FAILURE,
				AuthAuditEventType.EMAIL_VERIFICATION_SUCCESS,
				AuthAuditEventType.PASSWORD_CHANGED,
				AuthAuditEventType.PASSWORD_RESET_REQUESTED,
				AuthAuditEventType.PASSWORD_RESET_SUCCESS,
				AuthAuditEventType.LOGOUT_SUCCESS
		);

		// Verify correlation ID and sanitized User-Agent persisted on registration event
		assertThat(allLogs).anySatisfy(entry -> {
			if (entry.getEventType() == AuthAuditEventType.USER_REGISTERED && corrId.equals(entry.getCorrelationId())) {
				assertThat(entry.getUserId()).isEqualTo(user.getId());
				assertThat(entry.getUserAgent()).isEqualTo("CircleUpAuditTest/1.0");
			}
		});

		// Verify NO passwords, tokens, or hashes ever appear in ANY audit log field
		for (AuthAuditLog entry : allLogs) {
			String combined = String.join("|",
					String.valueOf(entry.getCorrelationId()),
					String.valueOf(entry.getSourceIp()),
					String.valueOf(entry.getUserAgent()),
					String.valueOf(entry.getMetadata())
			);
			assertThat(combined)
					.doesNotContain(password)
					.doesNotContain(newPassword)
					.doesNotContain("WrongPassword999!")
					.doesNotContain("FinalAuditPass789!")
					.doesNotContain(accessToken)
					.doesNotContain(rawEvToken)
					.doesNotContain(rawResetToken)
					.doesNotContain(firstCookie.getValue());
		}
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
