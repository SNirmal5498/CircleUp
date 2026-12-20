package com.circleup.auth.controller;

import com.circleup.auth.exception.EmailDeliveryException;
import com.circleup.auth.model.AuthUser;
import com.circleup.auth.model.EmailVerificationToken;
import com.circleup.auth.model.PlatformRole;
import com.circleup.auth.repository.AuthUserRepository;
import com.circleup.auth.repository.EmailOutboxRepository;
import com.circleup.auth.repository.EmailVerificationTokenRepository;
import com.circleup.auth.service.EmailOutboxWorker;
import com.circleup.auth.service.EmailVerificationSender;
import com.circleup.auth.service.EmailVerificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
		"circleup.rate-limit.key-prefix=circleup:auth:ev-uniform-test",
		"circleup.rate-limit.resend-verification.max-requests=20"
})
@ActiveProfiles("test")
class ResendVerificationUniformityIntegrationTest {

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private AuthUserRepository authUserRepository;

	@Autowired
	private EmailVerificationTokenRepository tokenRepository;

	@Autowired
	private EmailOutboxRepository outboxRepository;

	@Autowired
	private EmailOutboxWorker outboxWorker;

	@Autowired
	private PasswordEncoder passwordEncoder;

	@MockitoBean
	private EmailVerificationSender emailVerificationSender;

	private MockMvc mockMvc;

	@BeforeEach
	void setUp() {
		mockMvc = MockMvcBuilders.webAppContextSetup(context)
				.apply(springSecurity())
				.build();
		outboxRepository.deleteAll();
		tokenRepository.deleteAll();
		authUserRepository.deleteAll();
		reset(emailVerificationSender);
	}

	@Test
	void resendVerificationReturnsUniform202ForUnknownVerifiedSuccessAndDeliveryFailure() throws Exception {
		String unknownEmail = "unknown." + System.nanoTime() + "@circleup.test";
		String verifiedEmail = "verified." + System.nanoTime() + "@circleup.test";
		String unverifiedOkEmail = "unverified.ok." + System.nanoTime() + "@circleup.test";
		String unverifiedFailEmail = "unverified.fail." + System.nanoTime() + "@circleup.test";

		AuthUser verified = new AuthUser(verifiedEmail, passwordEncoder.encode("StrongPass123!"), PlatformRole.ROLE_USER);
		verified.setEmailVerified(true);
		authUserRepository.saveAndFlush(verified);

		authUserRepository.saveAndFlush(
				new AuthUser(unverifiedOkEmail, passwordEncoder.encode("StrongPass123!"), PlatformRole.ROLE_USER)
		);
		authUserRepository.saveAndFlush(
				new AuthUser(unverifiedFailEmail, passwordEncoder.encode("StrongPass123!"), PlatformRole.ROLE_USER)
		);

		doNothing().when(emailVerificationSender).sendVerificationEmail(eq(unverifiedOkEmail), any(), any());
		doThrow(new EmailDeliveryException("SMTP down"))
				.when(emailVerificationSender).sendVerificationEmail(eq(unverifiedFailEmail), any(), any());

		String unknownBody = performResend(unknownEmail);
		String verifiedBody = performResend(verifiedEmail);
		String unverifiedOkBody = performResend(unverifiedOkEmail);
		String unverifiedFailBody = performResend(unverifiedFailEmail);

		assertThat(verifiedBody).isEqualTo(unknownBody);
		assertThat(unverifiedOkBody).isEqualTo(unknownBody);
		assertThat(unverifiedFailBody).isEqualTo(unknownBody);
		assertThat(unverifiedOkBody).doesNotContain("token=");
		assertThat(unverifiedFailBody).doesNotContain("SMTP down", "token=");
	}

	@Test
	void smtpFailureInAsyncOutboxWorkerDoesNotCorruptIssuedTokenState() throws Exception {
		String email = "smtp.async." + System.nanoTime() + "@circleup.test";
		AuthUser user = authUserRepository.saveAndFlush(
				new AuthUser(email, passwordEncoder.encode("StrongPass123!"), PlatformRole.ROLE_USER)
		);

		String originalRawToken = "orig-verify-token-" + System.nanoTime();
		tokenRepository.saveAndFlush(new EmailVerificationToken(
				user,
				EmailVerificationService.sha256Hex(originalRawToken),
				Instant.now().plusSeconds(3600),
				Instant.now()
		));

		doThrow(new EmailDeliveryException("SMTP down"))
				.when(emailVerificationSender).sendVerificationEmail(eq(email), any(), any());

		performResend(email);
		// Outbox worker runs asynchronously outside the resend transaction.
		outboxWorker.processPendingBatch();

		// The newly issued token remains active and uncorrupted despite async SMTP failure.
		List<EmailVerificationToken> tokens = tokenRepository.findAll();
		long activeCount = tokens.stream().filter(t -> t.getConsumedAt() == null).count();
		assertThat(activeCount).isEqualTo(1L);
		assertThat(tokens.stream()
				.filter(t -> t.getConsumedAt() == null)
				.findFirst()
				.orElseThrow()
				.getTokenHash())
				.isNotEqualTo(EmailVerificationService.sha256Hex(originalRawToken));
	}

	@Test
	void concurrentResendRequestsLeaveExactlyOneActiveToken() throws Exception {
		String email = "conc.resend." + System.nanoTime() + "@circleup.test";
		authUserRepository.saveAndFlush(
				new AuthUser(email, passwordEncoder.encode("StrongPass123!"), PlatformRole.ROLE_USER)
		);
		doNothing().when(emailVerificationSender).sendVerificationEmail(eq(email), any(), any());

		CountDownLatch startGate = new CountDownLatch(1);
		ExecutorService pool = Executors.newFixedThreadPool(4);
		try {
			List<Future<String>> futures = List.of(
					pool.submit(() -> {
						startGate.await(5, TimeUnit.SECONDS);
						return performResend(email);
					}),
					pool.submit(() -> {
						startGate.await(5, TimeUnit.SECONDS);
						return performResend(email);
					}),
					pool.submit(() -> {
						startGate.await(5, TimeUnit.SECONDS);
						return performResend(email);
					}),
					pool.submit(() -> {
						startGate.await(5, TimeUnit.SECONDS);
						return performResend(email);
					})
			);
			startGate.countDown();
			for (Future<String> future : futures) {
				future.get(15, TimeUnit.SECONDS);
			}
		} finally {
			pool.shutdownNow();
		}

		long activeCount = tokenRepository.findAll().stream()
				.filter(t -> t.getConsumedAt() == null)
				.count();
		assertThat(activeCount).isEqualTo(1L);
	}

	private String performResend(String email) throws Exception {
		MvcResult result = mockMvc.perform(post("/api/auth/resend-verification")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"email":"%s"}
								""".formatted(email)))
				.andExpect(status().isAccepted())
				.andReturn();
		return result.getResponse().getContentAsString();
	}
}
