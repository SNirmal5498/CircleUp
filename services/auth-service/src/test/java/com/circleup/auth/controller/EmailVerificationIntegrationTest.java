package com.circleup.auth.controller;

import com.circleup.auth.exception.EmailDeliveryException;
import com.circleup.auth.model.AuthUser;
import com.circleup.auth.model.EmailVerificationToken;
import com.circleup.auth.repository.AuthUserRepository;
import com.circleup.auth.repository.EmailVerificationTokenRepository;
import com.circleup.auth.service.EmailOutboxWorker;
import com.circleup.auth.service.EmailVerificationSender;
import com.circleup.auth.service.EmailVerificationService;
import com.circleup.auth.service.UnconfiguredProdEmailVerificationSender;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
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
class EmailVerificationIntegrationTest {

	@TestConfiguration
	static class CapturingSenderConfig {
		@Bean
		@Primary
		CapturingEmailVerificationSender capturingEmailVerificationSender() {
			return new CapturingEmailVerificationSender();
		}
	}

	static class CapturingEmailVerificationSender implements EmailVerificationSender {
		final AtomicReference<String> lastUrl = new AtomicReference<>();
		final AtomicInteger sentCount = new AtomicInteger();
		volatile boolean failNext = false;

		void reset() {
			lastUrl.set(null);
			sentCount.set(0);
			failNext = false;
		}

		@Override
		public void sendVerificationEmail(String recipientEmail, String verificationUrl, Instant expiresAt) {
			if (failNext) {
				throw new EmailDeliveryException("Simulated SMTP outage");
			}
			lastUrl.set(verificationUrl);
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
	private EmailVerificationTokenRepository tokenRepository;

	@Autowired
	private CapturingEmailVerificationSender sender;

	@Autowired
	private EmailVerificationService verificationService;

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
	void registrationCreatesUnverifiedUserStoresHashedTokenAndVerifiesAtomically() throws Exception {
		String email = "ev.reg." + System.nanoTime() + "@circleup.test";
		register(email);
		outboxWorker.processPendingBatch();

		AuthUser user = authUserRepository.findByEmailIgnoreCase(email).orElseThrow();
		assertThat(user.isEmailVerified()).isFalse();

		String rawToken = sender.lastRawToken();
		String expectedHash = EmailVerificationService.sha256Hex(rawToken);
		List<EmailVerificationToken> tokens = tokenRepository.findAll().stream()
				.filter(t -> t.getUser().getId().equals(user.getId()))
				.toList();
		assertThat(tokens).hasSize(1);
		assertThat(tokens.getFirst().getTokenHash()).isEqualTo(expectedHash).isNotEqualTo(rawToken);

		// Optional-verification policy: unverified user can still log in.
		mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"email":"%s","password":"StrongPassword123!"}
								""".formatted(email)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.accessToken").isNotEmpty());

		// First verification succeeds.
		mockMvc.perform(post("/api/auth/verify-email")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"token":"%s"}
								""".formatted(rawToken)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.message").value("Email verified successfully."));

		AuthUser verified = authUserRepository.findByEmailIgnoreCase(email).orElseThrow();
		assertThat(verified.isEmailVerified()).isTrue();

		// Reusing the consumed token fails.
		mockMvc.perform(post("/api/auth/verify-email")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"token":"%s"}
								""".formatted(rawToken)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_VERIFICATION_TOKEN"))
				.andExpect(content().string(not(containsString(rawToken))));
	}

	@Test
	void invalidAndExpiredTokensAreRejected() throws Exception {
		mockMvc.perform(post("/api/auth/verify-email")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"token":"definitely-not-a-valid-token"}
								"""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_VERIFICATION_TOKEN"));

		String email = "ev.exp." + System.nanoTime() + "@circleup.test";
		register(email);
		AuthUser user = authUserRepository.findByEmailIgnoreCase(email).orElseThrow();

		String expiredRaw = "expired-token-value-" + System.nanoTime();
		tokenRepository.saveAndFlush(new EmailVerificationToken(
				user,
				EmailVerificationService.sha256Hex(expiredRaw),
				Instant.now().minusSeconds(60),
				Instant.now().minusSeconds(3600)
		));

		mockMvc.perform(post("/api/auth/verify-email")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"token":"%s"}
								""".formatted(expiredRaw)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_VERIFICATION_TOKEN"));
	}

	@Test
	void concurrentVerificationAllowsOnlyOneWinner() throws Exception {
		String email = "ev.conc." + System.nanoTime() + "@circleup.test";
		register(email);
		outboxWorker.processPendingBatch();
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
					verificationService.verifyEmail(rawToken);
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
	void resendInvalidatesOldTokenAndGivesUniformResponseForUnknownAndVerifiedUsers() throws Exception {
		String expectedMessage = "If an unverified account exists for this email, a verification link has been sent.";

		// Unknown email -> 202 uniform message, nothing sent.
		mockMvc.perform(post("/api/auth/resend-verification")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"email":"unknown.%d@circleup.test"}
								""".formatted(System.nanoTime())))
				.andExpect(status().isAccepted())
				.andExpect(jsonPath("$.message").value(expectedMessage));
		assertThat(sender.sentCount.get()).isZero();

		// Register -> resend invalidates old token.
		String email = "ev.resend." + System.nanoTime() + "@circleup.test";
		register(email);
		outboxWorker.processPendingBatch();
		String firstToken = sender.lastRawToken();

		mockMvc.perform(post("/api/auth/resend-verification")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"email":"%s"}
								""".formatted(email)))
				.andExpect(status().isAccepted())
				.andExpect(jsonPath("$.message").value(expectedMessage));
		outboxWorker.processPendingBatch();
		String secondToken = sender.lastRawToken();
		assertThat(secondToken).isNotEqualTo(firstToken);

		// Old token rejected.
		mockMvc.perform(post("/api/auth/verify-email")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"token":"%s"}
								""".formatted(firstToken)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_VERIFICATION_TOKEN"));

		// New token succeeds.
		mockMvc.perform(post("/api/auth/verify-email")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"token":"%s"}
								""".formatted(secondToken)))
				.andExpect(status().isOk());

		int sentBeforeVerifiedResend = sender.sentCount.get();
		// Already-verified user -> uniform 202, no email sent.
		mockMvc.perform(post("/api/auth/resend-verification")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"email":"%s"}
								""".formatted(email)))
				.andExpect(status().isAccepted())
				.andExpect(jsonPath("$.message").value(expectedMessage));
		assertThat(sender.sentCount.get()).isEqualTo(sentBeforeVerifiedResend);
	}

	@Test
	void resendDeliveryFailureReturnsUniform202Safely() throws Exception {
		String email = "ev.fail." + System.nanoTime() + "@circleup.test";
		register(email);
		sender.failNext = true;

		mockMvc.perform(post("/api/auth/resend-verification")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"email":"%s"}
								""".formatted(email)))
				.andExpect(status().isAccepted())
				.andExpect(jsonPath("$.message").value(
						"If an unverified account exists for this email, a verification link has been sent."))
				.andExpect(content().string(not(containsString("SMTP outage"))));
		outboxWorker.processPendingBatch();
	}

	@Test
	void unconfiguredProdSenderFailsFast() {
		UnconfiguredProdEmailVerificationSender prodSender = new UnconfiguredProdEmailVerificationSender();
		assertThatThrownBy(() -> prodSender.sendVerificationEmail(
				"user@circleup.test",
				"https://app.circleup.example/verify-email?token=secret",
				Instant.now().plusSeconds(3600)
		))
				.isInstanceOf(EmailDeliveryException.class)
				.hasMessageNotContaining("secret")
				.hasMessageNotContaining("user@circleup.test");
	}

	private void register(String email) throws Exception {
		mockMvc.perform(post("/api/auth/register")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"email":"%s","password":"StrongPassword123!"}
								""".formatted(email)))
				.andExpect(status().isCreated());
	}
}
