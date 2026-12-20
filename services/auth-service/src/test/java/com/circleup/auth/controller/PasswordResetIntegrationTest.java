package com.circleup.auth.controller;

import com.circleup.auth.exception.EmailDeliveryException;
import com.circleup.auth.model.AuthUser;
import com.circleup.auth.model.PasswordResetToken;
import com.circleup.auth.repository.AuthUserRepository;
import com.circleup.auth.repository.PasswordResetTokenRepository;
import com.circleup.auth.service.EmailOutboxWorker;
import com.circleup.auth.service.EmailVerificationService;
import com.circleup.auth.service.PasswordResetEmailSender;
import com.circleup.auth.service.PasswordResetService;
import com.circleup.auth.service.UnconfiguredProdPasswordResetEmailSender;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
class PasswordResetIntegrationTest {

	private static final String REFRESH_COOKIE_NAME = "circleup_refresh_token";
	private static final String ALLOWED_ORIGIN = "http://localhost:5173";
	private static final String UNIFORM_MESSAGE =
			"If an eligible account exists for this email, a password reset link has been sent.";

	@TestConfiguration
	static class CapturingResetSenderConfig {
		@Bean
		@Primary
		CapturingPasswordResetEmailSender capturingPasswordResetEmailSender() {
			return new CapturingPasswordResetEmailSender();
		}
	}

	static class CapturingPasswordResetEmailSender implements PasswordResetEmailSender {
		final AtomicReference<String> lastUrl = new AtomicReference<>();
		final AtomicInteger sentCount = new AtomicInteger();
		volatile boolean failNext = false;

		void reset() {
			lastUrl.set(null);
			sentCount.set(0);
			failNext = false;
		}

		@Override
		public void sendPasswordResetEmail(String recipientEmail, String resetUrl, Instant expiresAt) {
			if (failNext) {
				throw new EmailDeliveryException("Simulated SMTP failure");
			}
			lastUrl.set(resetUrl);
			sentCount.incrementAndGet();
		}

		String lastRawToken() {
			String url = lastUrl.get();
			assertThat(url).isNotBlank();
			int idx = url.indexOf("token=");
			assertThat(idx).isGreaterThanOrEqualTo(0);
			return URLDecoder.decode(url.substring(idx + 6), StandardCharsets.UTF_8);
		}
	}

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private AuthUserRepository authUserRepository;

	@Autowired
	private PasswordResetTokenRepository tokenRepository;

	@Autowired
	private PasswordEncoder passwordEncoder;

	@Autowired
	private CapturingPasswordResetEmailSender sender;

	@Autowired
	private PasswordResetService resetService;

	@Autowired
	private EmailOutboxWorker outboxWorker;

	private MockMvc mockMvc;

	@BeforeEach
	void setUp() {
		sender.reset();
		mockMvc = MockMvcBuilders.webAppContextSetup(context)
				.apply(springSecurity())
				.build();
	}

	@Test
	void forgotPasswordReturnsUniform202ForUnknownDisabledAndDeliveryFailure() throws Exception {
		// Unknown email -> 202 uniform message, nothing sent.
		mockMvc.perform(post("/api/auth/forgot-password")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"email":"nonexistent.%d@circleup.test"}
								""".formatted(System.nanoTime())))
				.andExpect(status().isAccepted())
				.andExpect(jsonPath("$.message").value(UNIFORM_MESSAGE));
		assertThat(sender.sentCount.get()).isZero();

		// Disabled account -> 202 uniform message, nothing sent.
		String disabledEmail = "pr.disabled." + System.nanoTime() + "@circleup.test";
		register(disabledEmail, "InitialPass123!");
		AuthUser disabledUser = authUserRepository.findByEmailIgnoreCase(disabledEmail).orElseThrow();
		disabledUser.setEnabled(false);
		authUserRepository.saveAndFlush(disabledUser);

		mockMvc.perform(post("/api/auth/forgot-password")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"email":"%s"}
								""".formatted(disabledEmail)))
				.andExpect(status().isAccepted())
				.andExpect(jsonPath("$.message").value(UNIFORM_MESSAGE));
		assertThat(sender.sentCount.get()).isZero();

		// Enabled account with delivery failure -> still returns 202 uniform message (no enumeration).
		String failEmail = "pr.fail." + System.nanoTime() + "@circleup.test";
		register(failEmail, "InitialPass123!");
		sender.failNext = true;

		mockMvc.perform(post("/api/auth/forgot-password")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"email":"%s"}
								""".formatted(failEmail)))
				.andExpect(status().isAccepted())
				.andExpect(jsonPath("$.message").value(UNIFORM_MESSAGE))
				.andExpect(content().string(not(containsString("SMTP failure"))));
		outboxWorker.processPendingBatch();
	}

	@Test
	void resetPasswordUpdatesHashRevokesAllRefreshFamiliesAndPreservesEmailVerified() throws Exception {
		String email = "pr.success." + System.nanoTime() + "@circleup.test";
		String oldPassword = "OldPassword123!";
		String newPassword = "ResetPassword456!";

		MvcResult regResult = register(email, oldPassword);
		Cookie firstSession = extractCookie(regResult);
		AuthUser user = authUserRepository.findByEmailIgnoreCase(email).orElseThrow();
		String originalHash = user.getPasswordHash();
		user.setEmailVerified(true);
		authUserRepository.saveAndFlush(user);

		// Create second independent session family.
		Cookie secondSession = extractCookie(login(email, oldPassword));

		// Request reset token twice: first token must be invalidated by the second request.
		forgotPassword(email);
		String firstToken = sender.lastRawToken();
		forgotPassword(email);
		String secondToken = sender.lastRawToken();
		assertThat(secondToken).isNotEqualTo(firstToken);

		// Verify DB stores ONLY SHA-256 hash, never raw token.
		String expectedHash = EmailVerificationService.sha256Hex(secondToken);
		List<PasswordResetToken> storedTokens = tokenRepository.findAll().stream()
				.filter(t -> t.getUser().getId().equals(user.getId()))
				.toList();
		assertThat(storedTokens).anySatisfy(t ->
				assertThat(t.getTokenHash()).isEqualTo(expectedHash).isNotEqualTo(secondToken)
		);

		// Superseded token fails.
		mockMvc.perform(post("/api/auth/reset-password")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"token":"%s","newPassword":"%s"}
								""".formatted(firstToken, newPassword)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_RESET_TOKEN"));

		// Valid token resets password without requiring JWT.
		MvcResult resetResult = mockMvc.perform(post("/api/auth/reset-password")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"token":"%s","newPassword":"%s"}
								""".formatted(secondToken, newPassword)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.message").value("Password has been reset successfully. Please sign in with your new password."))
				.andExpect(content().string(not(containsString(newPassword))))
				.andExpect(content().string(not(containsString(secondToken))))
				.andReturn();
		assertThat(resetResult.getResponse().getHeader(HttpHeaders.SET_COOKIE)).contains("Max-Age=0");

		// Password hash updated; emailVerified preserved as true.
		AuthUser updatedUser = authUserRepository.findByEmailIgnoreCase(email).orElseThrow();
		assertThat(updatedUser.getPasswordHash()).isNotEqualTo(originalHash);
		assertThat(passwordEncoder.matches(newPassword, updatedUser.getPasswordHash())).isTrue();
		assertThat(passwordEncoder.matches(oldPassword, updatedUser.getPasswordHash())).isFalse();
		assertThat(updatedUser.isEmailVerified()).isTrue();

		// Consumed token cannot be reused.
		mockMvc.perform(post("/api/auth/reset-password")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"token":"%s","newPassword":"AnotherPassword789!"}
								""".formatted(secondToken)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_RESET_TOKEN"));

		// Both active refresh-token families must be revoked.
		mockMvc.perform(post("/api/auth/refresh")
						.header(HttpHeaders.ORIGIN, ALLOWED_ORIGIN)
						.cookie(firstSession))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("INVALID_REFRESH_TOKEN"));

		mockMvc.perform(post("/api/auth/refresh")
						.header(HttpHeaders.ORIGIN, ALLOWED_ORIGIN)
						.cookie(secondSession))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("INVALID_REFRESH_TOKEN"));

		// Old password fails; new password succeeds.
		mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"email":"%s","password":"%s"}
								""".formatted(email, oldPassword)))
				.andExpect(status().isUnauthorized());

		mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"email":"%s","password":"%s"}
								""".formatted(email, newPassword)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.accessToken").isNotEmpty());
	}

	@Test
	void invalidExpiredAndValidationFailedResetsDoNotConsumeValidTokenOrRevokeSessions() throws Exception {
		String email = "pr.invalid." + System.nanoTime() + "@circleup.test";
		MvcResult regResult = register(email, "OriginalPass123!");
		Cookie sessionCookie = extractCookie(regResult);
		AuthUser user = authUserRepository.findByEmailIgnoreCase(email).orElseThrow();

		// Invalid token.
		mockMvc.perform(post("/api/auth/reset-password")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"token":"not-a-real-reset-token","newPassword":"ValidNewPass123!"}
								"""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_RESET_TOKEN"));

		// Expired token.
		String expiredRaw = "expired-reset-" + System.nanoTime();
		tokenRepository.saveAndFlush(new PasswordResetToken(
				user,
				EmailVerificationService.sha256Hex(expiredRaw),
				Instant.now().minusSeconds(60),
				Instant.now().minusSeconds(3600)
		));
		mockMvc.perform(post("/api/auth/reset-password")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"token":"%s","newPassword":"ValidNewPass123!"}
								""".formatted(expiredRaw)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_RESET_TOKEN"));

		// Weak/oversized password validation failure must NOT consume a valid token or revoke session.
		forgotPassword(email);
		String validToken = sender.lastRawToken();
		mockMvc.perform(post("/api/auth/reset-password")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"token":"%s","newPassword":"short"}
								""".formatted(validToken)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

		String multibytePassword = "é".repeat(37); // 74 UTF-8 bytes
		mockMvc.perform(post("/api/auth/reset-password")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"token":"%s","newPassword":"%s"}
								""".formatted(validToken, multibytePassword)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

		// Session is still valid.
		mockMvc.perform(post("/api/auth/refresh")
						.header(HttpHeaders.ORIGIN, ALLOWED_ORIGIN)
						.cookie(sessionCookie))
				.andExpect(status().isOk());

		// And the valid token can still be consumed once.
		mockMvc.perform(post("/api/auth/reset-password")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"token":"%s","newPassword":"ValidNewPass123!"}
								""".formatted(validToken)))
				.andExpect(status().isOk());
	}

	@Test
	void concurrentResetAttemptsAllowOnlyOneWinner() throws Exception {
		String email = "pr.conc." + System.nanoTime() + "@circleup.test";
		register(email, "OriginalPass123!");
		forgotPassword(email);
		String rawToken = sender.lastRawToken();

		CountDownLatch ready = new CountDownLatch(2);
		CountDownLatch go = new CountDownLatch(1);
		AtomicInteger successes = new AtomicInteger();
		AtomicInteger failures = new AtomicInteger();

		try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
			Runnable attempt = () -> {
				ready.countDown();
				try {
					go.await();
					resetService.resetPassword(rawToken, "ConcurrentNewPass123!");
					successes.incrementAndGet();
				} catch (Exception ex) {
					failures.incrementAndGet();
				}
			};
			Future<?> f1 = pool.submit(attempt);
			Future<?> f2 = pool.submit(attempt);
			ready.await();
			go.countDown();
			f1.get();
			f2.get();
		}

		assertThat(successes.get()).isEqualTo(1);
		assertThat(failures.get()).isEqualTo(1);
	}

	@Test
	void unconfiguredProdResetSenderFailsFastWithoutLeakingSecrets() {
		UnconfiguredProdPasswordResetEmailSender prodSender = new UnconfiguredProdPasswordResetEmailSender();
		assertThatThrownBy(() -> prodSender.sendPasswordResetEmail(
				"user@circleup.test",
				"https://app.circleup.example/reset-password?token=topsecret",
				Instant.now().plusSeconds(1800)
		))
				.isInstanceOf(EmailDeliveryException.class)
				.hasMessageNotContaining("topsecret")
				.hasMessageNotContaining("user@circleup.test");
	}

	private MvcResult register(String email, String password) throws Exception {
		return mockMvc.perform(post("/api/auth/register")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"email":"%s","password":"%s"}
								""".formatted(email, password)))
				.andExpect(status().isCreated())
				.andReturn();
	}

	private MvcResult login(String email, String password) throws Exception {
		return mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"email":"%s","password":"%s"}
								""".formatted(email, password)))
				.andExpect(status().isOk())
				.andReturn();
	}

	private void forgotPassword(String email) throws Exception {
		mockMvc.perform(post("/api/auth/forgot-password")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"email":"%s"}
								""".formatted(email)))
				.andExpect(status().isAccepted())
				.andExpect(jsonPath("$.message").value(UNIFORM_MESSAGE));
		outboxWorker.processPendingBatch();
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
