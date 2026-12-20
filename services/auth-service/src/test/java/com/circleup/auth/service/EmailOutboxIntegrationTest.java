package com.circleup.auth.service;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.circleup.auth.config.EmailOutboxProperties;
import com.circleup.auth.config.EmailVerificationProperties;
import com.circleup.auth.config.JwtProperties;
import com.circleup.auth.exception.EmailDeliveryException;
import com.circleup.auth.exception.OutboxPayloadException;
import com.circleup.auth.exception.UnsupportedOutboxMessageException;
import com.circleup.auth.model.AuthUser;
import com.circleup.auth.model.EmailOutboxMessage;
import com.circleup.auth.model.EmailOutboxStatus;
import com.circleup.auth.model.EmailOutboxType;
import com.circleup.auth.model.EmailVerificationToken;
import com.circleup.auth.model.PlatformRole;
import com.circleup.auth.repository.AuthUserRepository;
import com.circleup.auth.repository.EmailOutboxRepository;
import com.circleup.auth.repository.EmailVerificationTokenRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@SpringBootTest(properties = {
		"circleup.email-outbox.worker-enabled=false",
		"circleup.email-outbox.max-attempts=3",
		"circleup.email-outbox.initial-backoff=30s",
		"circleup.email-outbox.max-backoff=2m",
		"circleup.email-outbox.lock-lease=1m"
})
@ActiveProfiles("test")
class EmailOutboxIntegrationTest {

	@Autowired
	private AuthUserRepository authUserRepository;

	@Autowired
	private EmailVerificationTokenRepository verificationTokenRepository;

	@Autowired
	private EmailOutboxRepository outboxRepository;

	@Autowired
	private EmailOutboxService outboxService;

	@Autowired
	private EmailOutboxCryptoService cryptoService;

	@Autowired
	private EmailOutboxWorker outboxWorker;

	@Autowired
	private EmailVerificationService verificationService;

	@Autowired
	private PasswordResetService passwordResetService;

	@Autowired
	private EmailOutboxProperties outboxProperties;

	@Autowired
	private EmailVerificationProperties verificationProperties;

	@Autowired
	private PlatformTransactionManager transactionManager;

	@Autowired
	private PasswordEncoder passwordEncoder;

	@MockitoBean
	private EmailVerificationSender verificationSender;

	@MockitoBean
	private PasswordResetEmailSender passwordResetSender;

	@BeforeEach
	void setUp() {
		outboxRepository.deleteAll();
		verificationTokenRepository.deleteAll();
		authUserRepository.deleteAll();
		reset(verificationSender, passwordResetSender);
	}

	@Test
	void enqueueStoresEncryptedPayloadNeverPlaintextTokenAndWipesOnSent() {
		String email = "outbox.enc." + System.nanoTime() + "@circleup.test";
		AuthUser user = authUserRepository.saveAndFlush(
				new AuthUser(email, passwordEncoder.encode("StrongPass123!"), PlatformRole.ROLE_USER)
		);

		verificationService.issueAndSendVerification(user);

		List<EmailOutboxMessage> queued = outboxRepository.findAll();
		assertThat(queued).hasSize(1);
		EmailOutboxMessage msg = queued.getFirst();
		assertThat(msg.getEmailType()).isEqualTo(EmailOutboxType.EMAIL_VERIFICATION);
		assertThat(msg.getStatus()).isEqualTo(EmailOutboxStatus.PENDING);
		assertThat(msg.getEncryptedPayload()).isNotBlank();
		assertThat(msg.getEncryptedPayload()).doesNotContain("token=");
		assertThat(msg.getEncryptedPayload()).doesNotContain(email);

		// Delivery runs via worker and decrypts outside DB lock.
		AtomicReference<String> deliveredUrl = new AtomicReference<>();
		doAnswer(invocation -> {
			deliveredUrl.set(invocation.getArgument(1));
			return null;
		}).when(verificationSender).sendVerificationEmail(anyString(), anyString(), any());

		int processed = outboxWorker.processPendingBatch();
		assertThat(processed).isEqualTo(1);
		assertThat(deliveredUrl.get()).contains("token=");

		EmailOutboxMessage sent = outboxRepository.findById(msg.getId()).orElseThrow();
		assertThat(sent.getStatus()).isEqualTo(EmailOutboxStatus.SENT);
		assertThat(sent.getSentAt()).isNotNull();
		assertThat(sent.getEncryptedPayload()).isNull();
		assertThat(sent.getLockedUntil()).isNull();
		assertThat(sent.getLastErrorCode()).isNull();
	}

	@Test
	void rollbackOnOutboxFailureLeavesExistingVerificationTokenUsable() {
		String email = "outbox.rollback." + System.nanoTime() + "@circleup.test";
		AuthUser user = authUserRepository.saveAndFlush(
				new AuthUser(email, passwordEncoder.encode("StrongPass123!"), PlatformRole.ROLE_USER)
		);

		String originalToken = "orig-token-" + System.nanoTime();
		verificationTokenRepository.saveAndFlush(new EmailVerificationToken(
				user,
				EmailVerificationService.sha256Hex(originalToken),
				Instant.now().plusSeconds(3600),
				Instant.now()
		));

		EmailOutboxService failingOutbox = mock(EmailOutboxService.class);
		doThrow(new RuntimeException("Simulated DB outbox failure"))
				.when(failingOutbox).enqueueVerificationEmail(anyString(), anyString(), any());

		TransactionTemplate requiresNew = new TransactionTemplate(transactionManager);
		requiresNew.setPropagationBehavior(org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);

		EmailVerificationService serviceWithFailingOutbox = new EmailVerificationService(
				authUserRepository,
				verificationTokenRepository,
				failingOutbox,
				verificationProperties,
				requiresNew,
				Clock.systemUTC()
		);

		assertThatThrownBy(() -> serviceWithFailingOutbox.resendVerification(email))
				.isInstanceOf(RuntimeException.class);

		List<EmailVerificationToken> tokens = verificationTokenRepository.findAll();
		assertThat(tokens).hasSize(1);
		assertThat(tokens.getFirst().getConsumedAt()).isNull();
		assertThat(tokens.getFirst().getTokenHash()).isEqualTo(EmailVerificationService.sha256Hex(originalToken));
	}

	@Test
	void retriesWithExponentialBackoffAndMovesToDeadLetterWipingPayload() {
		Instant t0 = Instant.parse("2026-12-20T10:00:00Z");
		MutableClock mutableClock = new MutableClock(t0);

		EmailOutboxWorker clockWorker = new EmailOutboxWorker(
				outboxRepository,
				cryptoService,
				verificationSender,
				passwordResetSender,
				outboxProperties,
				transactionManager,
				mutableClock
		);

		EmailOutboxService clockOutboxService = new EmailOutboxService(
				outboxRepository,
				cryptoService,
				outboxProperties,
				mutableClock
		);

		String secretUrl = "https://app.circleup.example/reset-password?token=super-secret-reset-token";
		EmailOutboxMessage created = clockOutboxService.enqueuePasswordResetEmail(
				"retry@circleup.test",
				secretUrl,
				t0.plus(Duration.ofMinutes(30))
		);
		// Ensure next_attempt_at <= t0
		outboxRepository.findById(created.getId()).ifPresent(m ->
				assertThat(m.getEncryptedPayload()).doesNotContain("super-secret-reset-token")
		);

		doThrow(new EmailDeliveryException("SMTP connection timed out"))
				.when(passwordResetSender).sendPasswordResetEmail(anyString(), anyString(), any());

		Logger workerLogger = (Logger) LoggerFactory.getLogger(EmailOutboxWorker.class);
		ListAppender<ILoggingEvent> appender = new ListAppender<>();
		appender.start();
		workerLogger.addAppender(appender);

		try {
			// Attempt 1 -> PENDING with +30s backoff
			assertThat(clockWorker.processSingle(created.getId())).isTrue();
			EmailOutboxMessage after1 = outboxRepository.findById(created.getId()).orElseThrow();
			assertThat(after1.getStatus()).isEqualTo(EmailOutboxStatus.PENDING);
			assertThat(after1.getAttemptCount()).isEqualTo(1);
			assertThat(after1.getLastErrorCode()).isEqualTo("EmailDeliveryException");
			assertThat(after1.getNextAttemptAt()).isEqualTo(t0.plusSeconds(30));
			assertThat(after1.getEncryptedPayload()).isNotNull();

			// Before backoff elapses, worker cannot claim it.
			mutableClock.setInstant(t0.plusSeconds(10));
			assertThat(clockWorker.processSingle(created.getId())).isFalse();

			// Attempt 2 -> PENDING with +60s backoff
			mutableClock.setInstant(t0.plusSeconds(30));
			assertThat(clockWorker.processSingle(created.getId())).isTrue();
			EmailOutboxMessage after2 = outboxRepository.findById(created.getId()).orElseThrow();
			assertThat(after2.getStatus()).isEqualTo(EmailOutboxStatus.PENDING);
			assertThat(after2.getAttemptCount()).isEqualTo(2);
			assertThat(after2.getNextAttemptAt()).isEqualTo(t0.plusSeconds(90));

			// Attempt 3 (maxAttempts=3) -> DEAD_LETTER and payload wiped
			mutableClock.setInstant(t0.plusSeconds(90));
			assertThat(clockWorker.processSingle(created.getId())).isTrue();
			EmailOutboxMessage after3 = outboxRepository.findById(created.getId()).orElseThrow();
			assertThat(after3.getStatus()).isEqualTo(EmailOutboxStatus.DEAD_LETTER);
			assertThat(after3.getAttemptCount()).isEqualTo(3);
			assertThat(after3.getEncryptedPayload()).isNull();
			assertThat(after3.getLastErrorCode()).isEqualTo("EmailDeliveryException");

			// Privacy check: no raw token, URL, or exception message in worker logs
			assertThat(appender.list).isNotEmpty();
			assertThat(appender.list).allSatisfy(event -> {
				String msg = event.getFormattedMessage();
				assertThat(msg).doesNotContain("super-secret-reset-token");
				assertThat(msg).doesNotContain("https://app.circleup.example");
				assertThat(msg).doesNotContain("SMTP connection timed out");
			});
		} finally {
			workerLogger.detachAppender(appender);
		}
	}

	@Test
	void concurrentWorkersClaimSameMessageExactlyOnce() throws Exception {
		EmailOutboxMessage created = outboxService.enqueueVerificationEmail(
				"concurrent@circleup.test",
				"https://app.circleup.example/verify-email?token=once-only",
				Instant.now().plus(Duration.ofHours(1))
		);
		UUID id = created.getId();

		AtomicInteger sendCalls = new AtomicInteger();
		doAnswer(invocation -> {
			sendCalls.incrementAndGet();
			Thread.sleep(50);
			return null;
		}).when(verificationSender).sendVerificationEmail(anyString(), anyString(), any());

		CountDownLatch startGate = new CountDownLatch(1);
		ExecutorService pool = Executors.newFixedThreadPool(4);
		try {
			List<Future<Boolean>> futures = List.of(
					pool.submit(() -> {
						startGate.await(5, TimeUnit.SECONDS);
						return outboxWorker.processSingle(id);
					}),
					pool.submit(() -> {
						startGate.await(5, TimeUnit.SECONDS);
						return outboxWorker.processSingle(id);
					}),
					pool.submit(() -> {
						startGate.await(5, TimeUnit.SECONDS);
						return outboxWorker.processSingle(id);
					}),
					pool.submit(() -> {
						startGate.await(5, TimeUnit.SECONDS);
						return outboxWorker.processSingle(id);
					})
			);
			startGate.countDown();
			long claimedCount = 0;
			for (Future<Boolean> f : futures) {
				if (f.get(15, TimeUnit.SECONDS)) {
					claimedCount++;
				}
			}
			assertThat(claimedCount).isEqualTo(1L);
		} finally {
			pool.shutdownNow();
		}

		assertThat(sendCalls.get()).isEqualTo(1);
		verify(verificationSender, times(1)).sendVerificationEmail(anyString(), anyString(), any());
		assertThat(outboxRepository.findById(id).orElseThrow().getStatus()).isEqualTo(EmailOutboxStatus.SENT);
	}

	@Test
	void staleProcessingMessageIsRecoveredAndDelivered() {
		Instant t0 = Instant.parse("2026-12-20T12:00:00Z");
		MutableClock mutableClock = new MutableClock(t0);

		EmailOutboxWorker clockWorker = new EmailOutboxWorker(
				outboxRepository,
				cryptoService,
				verificationSender,
				passwordResetSender,
				outboxProperties,
				transactionManager,
				mutableClock
		);

		EmailOutboxService clockOutboxService = new EmailOutboxService(
				outboxRepository,
				cryptoService,
				outboxProperties,
				mutableClock
		);

		EmailOutboxMessage msg = clockOutboxService.enqueueVerificationEmail(
				"stale@circleup.test",
				"https://app.circleup.example/verify-email?token=recover-me",
				t0.plus(Duration.ofHours(1))
		);

		// Simulate worker crash after claiming the row
		TransactionTemplate tx = new TransactionTemplate(transactionManager);
		tx.executeWithoutResult(status -> outboxRepository.claimMessage(
				msg.getId(),
				EmailOutboxStatus.PENDING,
				EmailOutboxStatus.PROCESSING,
				UUID.randomUUID().toString(),
				t0.plus(Duration.ofMinutes(1)),
				t0
		));

		// Before lease expiry, nothing recovered.
		mutableClock.setInstant(t0.plusSeconds(30));
		assertThat(clockWorker.processPendingBatch()).isZero();

		// After lease expiry, stale row is recovered to PENDING and sent.
		mutableClock.setInstant(t0.plus(Duration.ofMinutes(2)));
		assertThat(clockWorker.processPendingBatch()).isEqualTo(1);
		assertThat(outboxRepository.findById(msg.getId()).orElseThrow().getStatus()).isEqualTo(EmailOutboxStatus.SENT);
		verify(verificationSender, times(1)).sendVerificationEmail(anyString(), anyString(), any());
	}

	@Test
	void passwordResetRequestEnqueuesOutboxAtomicallyWithNoDirectSmtpCall() {
		String email = "pr.outbox." + System.nanoTime() + "@circleup.test";
		authUserRepository.saveAndFlush(
				new AuthUser(email, passwordEncoder.encode("StrongPass123!"), PlatformRole.ROLE_USER)
		);

		passwordResetService.requestPasswordReset(email);

		// Zero synchronous SMTP calls before worker runs.
		verify(passwordResetSender, times(0)).sendPasswordResetEmail(anyString(), anyString(), any());
		assertThat(outboxRepository.countByStatus(EmailOutboxStatus.PENDING)).isEqualTo(1L);

		// Worker delivers asynchronously.
		assertThat(outboxWorker.processPendingBatch()).isEqualTo(1);
		verify(passwordResetSender, times(1)).sendPasswordResetEmail(anyString(), anyString(), any());
		assertThat(outboxRepository.countByStatus(EmailOutboxStatus.SENT)).isEqualTo(1L);
	}

	@Test
	void staleWorkerWithOldClaimTokenCannotOverwriteNewerWorkerStatus() {
		Instant t0 = Instant.parse("2026-12-20T14:00:00Z");
		MutableClock mutableClock = new MutableClock(t0);
		EmailOutboxService clockOutboxService = new EmailOutboxService(
				outboxRepository,
				cryptoService,
				outboxProperties,
				mutableClock
		);
		EmailOutboxWorker clockWorker = new EmailOutboxWorker(
				outboxRepository,
				cryptoService,
				verificationSender,
				passwordResetSender,
				outboxProperties,
				transactionManager,
				mutableClock
		);

		EmailOutboxMessage msg = clockOutboxService.enqueueVerificationEmail(
				"fencing@circleup.test",
				"https://app.circleup.example/verify-email?token=fenced-token",
				t0.plus(Duration.ofHours(1))
		);

		// Worker A claims the message with an old claimToken.
		String workerAClaimToken = "worker-a-claim-" + UUID.randomUUID();
		TransactionTemplate tx = new TransactionTemplate(transactionManager);
		int claimedByA = tx.execute(status -> outboxRepository.claimMessage(
				msg.getId(),
				EmailOutboxStatus.PENDING,
				EmailOutboxStatus.PROCESSING,
				workerAClaimToken,
				t0.plus(Duration.ofMinutes(1)),
				t0
		));
		assertThat(claimedByA).isEqualTo(1);

		// Lease expires; Worker B recovers the stale lock, claims with a new token, and delivers.
		mutableClock.setInstant(t0.plus(Duration.ofMinutes(2)));
		assertThat(clockWorker.processPendingBatch()).isEqualTo(1);
		EmailOutboxMessage afterB = outboxRepository.findById(msg.getId()).orElseThrow();
		assertThat(afterB.getStatus()).isEqualTo(EmailOutboxStatus.SENT);
		assertThat(afterB.getClaimToken()).isNull();

		// Worker A resumes late and attempts to overwrite status using its stale claimToken -> 0 rows affected.
		int retryRows = tx.execute(status -> outboxRepository.markRetryIfOwned(
				msg.getId(),
				EmailOutboxStatus.PROCESSING,
				workerAClaimToken,
				EmailOutboxStatus.PENDING,
				"EmailDeliveryException",
				t0.plus(Duration.ofMinutes(5)),
				t0.plus(Duration.ofMinutes(3))
		));
		int deadLetterRows = tx.execute(status -> outboxRepository.markDeadLetterIfOwned(
				msg.getId(),
				EmailOutboxStatus.PROCESSING,
				workerAClaimToken,
				EmailOutboxStatus.DEAD_LETTER,
				"EmailDeliveryException",
				t0.plus(Duration.ofMinutes(3))
		));
		int sentRows = tx.execute(status -> outboxRepository.markSentIfOwned(
				msg.getId(),
				EmailOutboxStatus.PROCESSING,
				workerAClaimToken,
				EmailOutboxStatus.SENT,
				t0.plus(Duration.ofMinutes(3))
		));

		assertThat(retryRows).isZero();
		assertThat(deadLetterRows).isZero();
		assertThat(sentRows).isZero();
		assertThat(outboxRepository.findById(msg.getId()).orElseThrow().getStatus()).isEqualTo(EmailOutboxStatus.SENT);
	}

	@Test
	void expiredMessageIsDiscardedWithoutDispatchAndPayloadIsWiped() {
		Instant t0 = Instant.parse("2026-12-20T15:00:00Z");
		MutableClock mutableClock = new MutableClock(t0);
		EmailOutboxService clockOutboxService = new EmailOutboxService(
				outboxRepository,
				cryptoService,
				outboxProperties,
				mutableClock
		);
		EmailOutboxWorker clockWorker = new EmailOutboxWorker(
				outboxRepository,
				cryptoService,
				verificationSender,
				passwordResetSender,
				outboxProperties,
				transactionManager,
				mutableClock
		);

		EmailOutboxMessage msg = clockOutboxService.enqueuePasswordResetEmail(
				"expired@circleup.test",
				"https://app.circleup.example/reset-password?token=expired-secret",
				t0.plus(Duration.ofMinutes(30))
		);

		// Advance clock past expiresAt before worker runs.
		mutableClock.setInstant(t0.plus(Duration.ofMinutes(31)));
		assertThat(clockWorker.processPendingBatch()).isEqualTo(1);

		verify(passwordResetSender, times(0)).sendPasswordResetEmail(anyString(), anyString(), any());
		EmailOutboxMessage discarded = outboxRepository.findById(msg.getId()).orElseThrow();
		assertThat(discarded.getStatus()).isEqualTo(EmailOutboxStatus.DEAD_LETTER);
		assertThat(discarded.getLastErrorCode()).isEqualTo(EmailOutboxWorker.ERROR_CODE_TOKEN_EXPIRED);
		assertThat(discarded.getEncryptedPayload()).isNull();
		assertThat(discarded.getClaimToken()).isNull();
	}

	@Test
	void permanentDecryptionFailureMovesDirectlyToDeadLetterWithoutRetrying() {
		Instant t0 = Instant.parse("2026-12-20T16:00:00Z");
		MutableClock mutableClock = new MutableClock(t0);
		EmailOutboxWorker clockWorker = new EmailOutboxWorker(
				outboxRepository,
				cryptoService,
				verificationSender,
				passwordResetSender,
				outboxProperties,
				transactionManager,
				mutableClock
		);

		// Persist a corrupted ciphertext directly.
		EmailOutboxMessage corrupted = outboxRepository.saveAndFlush(new EmailOutboxMessage(
				EmailOutboxType.EMAIL_VERIFICATION,
				"corrupt@circleup.test",
				"not-valid-iv:not-valid-ciphertext",
				t0.plus(Duration.ofHours(1)),
				3,
				t0
		));

		assertThat(clockWorker.processSingle(corrupted.getId())).isTrue();
		verify(verificationSender, times(0)).sendVerificationEmail(anyString(), anyString(), any());

		EmailOutboxMessage dead = outboxRepository.findById(corrupted.getId()).orElseThrow();
		assertThat(dead.getStatus()).isEqualTo(EmailOutboxStatus.DEAD_LETTER);
		assertThat(dead.getAttemptCount()).isEqualTo(1);
		assertThat(dead.getEncryptedPayload()).isNull();
		assertThat(dead.getLastErrorCode()).isEqualTo(OutboxPayloadException.class.getSimpleName());
	}

	@Test
	void cryptoServiceEnforcesDedicatedKeyInProdAndDetectsTampering() {
		JwtProperties jwt = new JwtProperties();
		jwt.setSecret("jwt-signing-secret-that-is-at-least-32-bytes-long");

		EmailOutboxProperties emptyKey = new EmailOutboxProperties();
		emptyKey.setEncryptionKey("");
		assertThatThrownBy(() -> new EmailOutboxCryptoService(emptyKey, jwt, true))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("AUTH_EMAIL_OUTBOX_ENCRYPTION_KEY");

		EmailOutboxProperties reusedKey = new EmailOutboxProperties();
		reusedKey.setEncryptionKey(jwt.getSecret());
		assertThatThrownBy(() -> new EmailOutboxCryptoService(reusedKey, jwt, true))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("distinct from JWT_SECRET");

		EmailOutboxProperties validKey = new EmailOutboxProperties();
		validKey.setEncryptionKey("dedicated-outbox-key-that-is-at-least-32-bytes!!");
		EmailOutboxCryptoService prodCrypto = new EmailOutboxCryptoService(validKey, jwt, true);

		String encrypted = prodCrypto.encrypt("https://app.circleup.example/verify-email?token=abc");
		assertThat(prodCrypto.decrypt(encrypted)).isEqualTo("https://app.circleup.example/verify-email?token=abc");

		// Invalid IV length rejected
		String badIv = java.util.Base64.getEncoder().encodeToString(new byte[8]) + ":" + encrypted.split(":")[1];
		assertThatThrownBy(() -> prodCrypto.decrypt(badIv))
				.isInstanceOf(OutboxPayloadException.class);

		// Wrong key rejected
		EmailOutboxProperties otherKey = new EmailOutboxProperties();
		otherKey.setEncryptionKey("another-dedicated-outbox-key-at-least-32-bytes!!");
		EmailOutboxCryptoService otherCrypto = new EmailOutboxCryptoService(otherKey, jwt, true);
		assertThatThrownBy(() -> otherCrypto.decrypt(encrypted))
				.isInstanceOf(OutboxPayloadException.class);
	}

	@Test
	void failureClassificationOnlyTreatsExplicitOutboxExceptionsAsPermanent() {
		assertThat(EmailOutboxWorker.isPermanentFailure(new OutboxPayloadException("bad payload"))).isTrue();
		assertThat(EmailOutboxWorker.isPermanentFailure(new UnsupportedOutboxMessageException("unknown type"))).isTrue();
		assertThat(EmailOutboxWorker.isPermanentFailure(new EmailDeliveryException("smtp timeout"))).isFalse();
		assertThat(EmailOutboxWorker.isPermanentFailure(new IllegalStateException("pool closed"))).isFalse();
		assertThat(EmailOutboxWorker.isPermanentFailure(new IllegalArgumentException("transient arg error"))).isFalse();

		// Verify a generic IllegalStateException from sender retries rather than dead-lettering immediately.
		Instant t0 = Instant.parse("2026-12-20T17:00:00Z");
		MutableClock mutableClock = new MutableClock(t0);
		EmailOutboxService clockOutboxService = new EmailOutboxService(
				outboxRepository,
				cryptoService,
				outboxProperties,
				mutableClock
		);
		EmailOutboxWorker clockWorker = new EmailOutboxWorker(
				outboxRepository,
				cryptoService,
				verificationSender,
				passwordResetSender,
				outboxProperties,
				transactionManager,
				mutableClock
		);

		EmailOutboxMessage msg = clockOutboxService.enqueueVerificationEmail(
				"transient@circleup.test",
				"https://app.circleup.example/verify-email?token=retry-me",
				t0.plus(Duration.ofHours(1))
		);

		doThrow(new IllegalStateException("Transient connection pool state"))
				.when(verificationSender).sendVerificationEmail(anyString(), anyString(), any());

		assertThat(clockWorker.processSingle(msg.getId())).isTrue();
		EmailOutboxMessage afterFirstAttempt = outboxRepository.findById(msg.getId()).orElseThrow();
		assertThat(afterFirstAttempt.getStatus()).isEqualTo(EmailOutboxStatus.PENDING);
		assertThat(afterFirstAttempt.getAttemptCount()).isEqualTo(1);
		assertThat(afterFirstAttempt.getEncryptedPayload()).isNotNull();
	}

	@Test
	void retentionCleanupDeletesOnlyOldTerminalRecordsAndPreservesPendingAndProcessing() {
		Instant now = Instant.parse("2026-12-20T18:00:00Z");
		MutableClock mutableClock = new MutableClock(now);
		EmailOutboxProperties retentionProps = new EmailOutboxProperties();
		retentionProps.setRetentionEnabled(true);
		retentionProps.setSentRetention(Duration.ofDays(30));
		retentionProps.setDeadLetterRetention(Duration.ofDays(90));
		retentionProps.setMaxAttempts(3);

		EmailOutboxWorker retentionWorker = new EmailOutboxWorker(
				outboxRepository,
				cryptoService,
				verificationSender,
				passwordResetSender,
				retentionProps,
				transactionManager,
				mutableClock
		);

		// Old SENT (40 days ago) -> deleted
		EmailOutboxMessage oldSent = new EmailOutboxMessage(
				EmailOutboxType.EMAIL_VERIFICATION, "old.sent@circleup.test", "enc", now.minus(Duration.ofDays(39)), 3, now.minus(Duration.ofDays(40))
		);
		oldSent.markSent(now.minus(Duration.ofDays(40)));
		outboxRepository.saveAndFlush(oldSent);

		// Recent SENT (5 days ago) -> kept
		EmailOutboxMessage recentSent = new EmailOutboxMessage(
				EmailOutboxType.EMAIL_VERIFICATION, "recent.sent@circleup.test", "enc", now.plus(Duration.ofHours(1)), 3, now.minus(Duration.ofDays(5))
		);
		recentSent.markSent(now.minus(Duration.ofDays(5)));
		outboxRepository.saveAndFlush(recentSent);

		// Old DEAD_LETTER (100 days ago) -> deleted
		EmailOutboxMessage oldDead = new EmailOutboxMessage(
				EmailOutboxType.PASSWORD_RESET, "old.dead@circleup.test", "enc", now.minus(Duration.ofDays(99)), 3, now.minus(Duration.ofDays(100))
		);
		oldDead.markDeadLetter("EmailDeliveryException", now.minus(Duration.ofDays(100)));
		outboxRepository.saveAndFlush(oldDead);

		// Recent DEAD_LETTER (10 days ago) -> kept
		EmailOutboxMessage recentDead = new EmailOutboxMessage(
				EmailOutboxType.PASSWORD_RESET, "recent.dead@circleup.test", "enc", now.minus(Duration.ofDays(9)), 3, now.minus(Duration.ofDays(10))
		);
		recentDead.markDeadLetter("EmailDeliveryException", now.minus(Duration.ofDays(10)));
		outboxRepository.saveAndFlush(recentDead);

		// Old PENDING (120 days ago) -> MUST NEVER be deleted
		EmailOutboxMessage oldPending = outboxRepository.saveAndFlush(new EmailOutboxMessage(
				EmailOutboxType.EMAIL_VERIFICATION, "old.pending@circleup.test", "enc", now.plus(Duration.ofHours(1)), 3, now.minus(Duration.ofDays(120))
		));

		// Old PROCESSING (120 days ago) -> MUST NEVER be deleted
		EmailOutboxMessage oldProcessing = outboxRepository.saveAndFlush(new EmailOutboxMessage(
				EmailOutboxType.EMAIL_VERIFICATION, "old.processing@circleup.test", "enc", now.plus(Duration.ofHours(1)), 3, now.minus(Duration.ofDays(120))
		));
		TransactionTemplate tx = new TransactionTemplate(transactionManager);
		tx.executeWithoutResult(status -> outboxRepository.claimMessage(
				oldProcessing.getId(),
				EmailOutboxStatus.PENDING,
				EmailOutboxStatus.PROCESSING,
				UUID.randomUUID().toString(),
				now.plus(Duration.ofMinutes(2)),
				now.minus(Duration.ofDays(120))
		));

		int deleted = retentionWorker.purgeOldTerminalMessages();
		assertThat(deleted).isEqualTo(2);

		assertThat(outboxRepository.findById(oldSent.getId())).isEmpty();
		assertThat(outboxRepository.findById(oldDead.getId())).isEmpty();
		assertThat(outboxRepository.findById(recentSent.getId())).isPresent();
		assertThat(outboxRepository.findById(recentDead.getId())).isPresent();
		assertThat(outboxRepository.findById(oldPending.getId())).isPresent();
		assertThat(outboxRepository.findById(oldProcessing.getId())).isPresent();
	}

	@Test
	void databaseCheckConstraintsRejectInvalidMaxAttempts() {
		EmailOutboxMessage invalid = new EmailOutboxMessage(
				EmailOutboxType.EMAIL_VERIFICATION,
				"bad.max@circleup.test",
				"enc-payload",
				Instant.now().plus(Duration.ofHours(1)),
				0,
				Instant.now()
		);
		assertThatThrownBy(() -> outboxRepository.saveAndFlush(invalid))
				.isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
	}

	private static final class MutableClock extends Clock {
		private Instant current;

		private MutableClock(Instant initial) {
			this.current = initial;
		}

		void setInstant(Instant instant) {
			this.current = instant;
		}

		@Override
		public ZoneOffset getZone() {
			return ZoneOffset.UTC;
		}

		@Override
		public Clock withZone(java.time.ZoneId zone) {
			return this;
		}

		@Override
		public Instant instant() {
			return current;
		}
	}
}
