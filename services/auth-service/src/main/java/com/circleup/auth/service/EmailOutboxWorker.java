package com.circleup.auth.service;

import com.circleup.auth.config.EmailOutboxProperties;
import com.circleup.auth.exception.OutboxPayloadException;
import com.circleup.auth.exception.UnsupportedOutboxMessageException;
import com.circleup.auth.model.EmailOutboxMessage;
import com.circleup.auth.model.EmailOutboxStatus;
import com.circleup.auth.model.EmailOutboxType;
import com.circleup.auth.repository.EmailOutboxRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Asynchronous background worker that drains {@code auth.email_outbox}.
 * Claims messages atomically with a unique fencing {@code claimToken} in short
 * database transactions, skips and discards expired messages before dispatch,
 * executes SMTP delivery strictly outside any DB transaction or row lock,
 * distinguishes permanent vs transient failures, retries transient failures with
 * bounded exponential backoff, recovers stale claims after crashes, and wipes
 * encrypted payloads upon {@code SENT} or {@code DEAD_LETTER}.
 */
@Service
public class EmailOutboxWorker {

	static final String ERROR_CODE_TOKEN_EXPIRED = "TOKEN_EXPIRED";
	private static final Logger log = LoggerFactory.getLogger(EmailOutboxWorker.class);

	private final EmailOutboxRepository outboxRepository;
	private final EmailOutboxCryptoService cryptoService;
	private final EmailVerificationSender verificationSender;
	private final PasswordResetEmailSender passwordResetSender;
	private final EmailOutboxProperties properties;
	private final TransactionTemplate requiresNewTx;
	private final Clock clock;

	@Autowired
	public EmailOutboxWorker(
			EmailOutboxRepository outboxRepository,
			EmailOutboxCryptoService cryptoService,
			EmailVerificationSender verificationSender,
			PasswordResetEmailSender passwordResetSender,
			EmailOutboxProperties properties,
			PlatformTransactionManager transactionManager
	) {
		this(
				outboxRepository,
				cryptoService,
				verificationSender,
				passwordResetSender,
				properties,
				transactionManager,
				Clock.systemUTC()
		);
	}

	public EmailOutboxWorker(
			EmailOutboxRepository outboxRepository,
			EmailOutboxCryptoService cryptoService,
			EmailVerificationSender verificationSender,
			PasswordResetEmailSender passwordResetSender,
			EmailOutboxProperties properties,
			PlatformTransactionManager transactionManager,
			Clock clock
	) {
		this.outboxRepository = Objects.requireNonNull(outboxRepository, "outboxRepository must not be null");
		this.cryptoService = Objects.requireNonNull(cryptoService, "cryptoService must not be null");
		this.verificationSender = Objects.requireNonNull(verificationSender, "verificationSender must not be null");
		this.passwordResetSender = Objects.requireNonNull(passwordResetSender, "passwordResetSender must not be null");
		this.properties = Objects.requireNonNull(properties, "properties must not be null");
		this.clock = Objects.requireNonNull(clock, "clock must not be null");
		this.requiresNewTx = new TransactionTemplate(
				Objects.requireNonNull(transactionManager, "transactionManager must not be null")
		);
		this.requiresNewTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
	}

	@Scheduled(fixedDelayString = "${circleup.email-outbox.poll-interval-ms:5000}")
	public void pollAndProcess() {
		if (!properties.isWorkerEnabled()) {
			return;
		}
		processPendingBatch();
	}

	/**
	 * Recovers stale claims and processes up to {@code batchSize} ready outbox messages.
	 * Returns the number of messages claimed and attempted by this invocation.
	 */
	public int processPendingBatch() {
		Instant now = now();
		recoverStaleClaims(now);

		int batchSize = Math.max(1, properties.getBatchSize());
		List<UUID> candidateIds = outboxRepository.findReadyMessageIds(
				EmailOutboxStatus.PENDING,
				now,
				PageRequest.of(0, batchSize)
		);

		int claimedCount = 0;
		for (UUID messageId : candidateIds) {
			if (processSingle(messageId)) {
				claimedCount++;
			}
		}
		return claimedCount;
	}

	/**
	 * Attempts to atomically claim and deliver a single outbox message.
	 * Returns {@code true} if this worker won the claim.
	 */
	public boolean processSingle(UUID messageId) {
		ClaimedMessage claimed = claimAndLoad(messageId);
		if (claimed == null) {
			return false;
		}

		// Never dispatch already-expired verification/reset links; wipe payload immediately.
		Instant now = now();
		if (!claimed.expiresAt().isAfter(now)) {
			markExpired(claimed, now);
			return true;
		}

		// Execute SMTP / email delivery strictly outside any DB transaction or row lock.
		try {
			dispatch(claimed);
			markSent(claimed);
		} catch (RuntimeException ex) {
			String errorCode = sanitizeErrorCode(ex.getClass().getSimpleName());
			boolean permanent = isPermanentFailure(ex);
			handleFailure(claimed, errorCode, permanent);
		}
		return true;
	}

	private void recoverStaleClaims(Instant now) {
		Integer recovered = requiresNewTx.execute(status ->
				outboxRepository.recoverStaleLocks(EmailOutboxStatus.PROCESSING, EmailOutboxStatus.PENDING, now)
		);
		if (recovered != null && recovered > 0) {
			log.warn("Recovered {} stale PROCESSING email outbox messages", recovered);
		}
	}

	private ClaimedMessage claimAndLoad(UUID messageId) {
		Instant now = now();
		Duration lease = positiveOrDefault(properties.getLockLease(), Duration.ofMinutes(2));
		Instant lockedUntil = now.plus(lease);
		String claimToken = UUID.randomUUID().toString();

		return requiresNewTx.execute(status -> {
			int updated = outboxRepository.claimMessage(
					messageId,
					EmailOutboxStatus.PENDING,
					EmailOutboxStatus.PROCESSING,
					claimToken,
					lockedUntil,
					now
			);
			if (updated != 1) {
				return null;
			}
			EmailOutboxMessage message = outboxRepository.findById(messageId).orElse(null);
			if (message == null) {
				return null;
			}
			return new ClaimedMessage(
					message.getId(),
					message.getEmailType(),
					message.getRecipientEmail(),
					message.getEncryptedPayload(),
					message.getExpiresAt(),
					message.getAttemptCount(),
					message.getMaxAttempts(),
					claimToken
			);
		});
	}

	private void dispatch(ClaimedMessage claimed) {
		String actionUrl = cryptoService.decrypt(claimed.encryptedPayload());
		if (claimed.type() == EmailOutboxType.EMAIL_VERIFICATION) {
			verificationSender.sendVerificationEmail(claimed.recipientEmail(), actionUrl, claimed.expiresAt());
		} else if (claimed.type() == EmailOutboxType.PASSWORD_RESET) {
			passwordResetSender.sendPasswordResetEmail(claimed.recipientEmail(), actionUrl, claimed.expiresAt());
		} else {
			throw new UnsupportedOutboxMessageException("Unsupported outbox email type.");
		}
	}

	private void markSent(ClaimedMessage claimed) {
		Instant now = now();
		Integer updated = requiresNewTx.execute(status -> outboxRepository.markSentIfOwned(
				claimed.id(),
				EmailOutboxStatus.PROCESSING,
				claimed.claimToken(),
				EmailOutboxStatus.SENT,
				now
		));
		if (updated != null && updated == 1) {
			log.info(
					"Outbox email sent (messageId={}, type={}, attempt={})",
					claimed.id(),
					claimed.type(),
					claimed.attemptCount() + 1
			);
		} else {
			log.warn(
					"Skipped SENT update; claim ownership lost (messageId={}, type={})",
					claimed.id(),
					claimed.type()
			);
		}
	}

	private void markExpired(ClaimedMessage claimed, Instant now) {
		Integer updated = requiresNewTx.execute(status -> outboxRepository.markExpiredIfOwned(
				claimed.id(),
				EmailOutboxStatus.PROCESSING,
				claimed.claimToken(),
				EmailOutboxStatus.DEAD_LETTER,
				ERROR_CODE_TOKEN_EXPIRED,
				now
		));
		if (updated != null && updated == 1) {
			log.info(
					"Outbox email discarded as expired (messageId={}, type={})",
					claimed.id(),
					claimed.type()
			);
		} else {
			log.warn(
					"Skipped EXPIRED update; claim ownership lost (messageId={}, type={})",
					claimed.id(),
					claimed.type()
			);
		}
	}

	private void handleFailure(ClaimedMessage claimed, String errorCode, boolean permanent) {
		Instant now = now();
		int nextAttemptNumber = claimed.attemptCount() + 1;
		boolean deadLetter = permanent || nextAttemptNumber >= claimed.maxAttempts();

		Integer updated = requiresNewTx.execute(status -> {
			if (deadLetter) {
				return outboxRepository.markDeadLetterIfOwned(
						claimed.id(),
						EmailOutboxStatus.PROCESSING,
						claimed.claimToken(),
						EmailOutboxStatus.DEAD_LETTER,
						errorCode,
						now
				);
			}
			Duration backoff = computeBackoff(nextAttemptNumber);
			Instant nextAttemptAt = now.plus(backoff);
			return outboxRepository.markRetryIfOwned(
					claimed.id(),
					EmailOutboxStatus.PROCESSING,
					claimed.claimToken(),
					EmailOutboxStatus.PENDING,
					errorCode,
					nextAttemptAt,
					now
			);
		});

		if (updated == null || updated != 1) {
			log.warn(
					"Skipped failure update; claim ownership lost (messageId={}, type={})",
					claimed.id(),
					claimed.type()
			);
			return;
		}

		if (deadLetter) {
			log.error(
					"Outbox email moved to DEAD_LETTER (messageId={}, type={}, attempts={}, permanent={}, errorCode={})",
					claimed.id(),
					claimed.type(),
					nextAttemptNumber,
					permanent,
					errorCode
			);
		} else {
			log.warn(
					"Outbox email delivery failed; scheduled retry (messageId={}, type={}, attempt={}, errorCode={})",
					claimed.id(),
					claimed.type(),
					nextAttemptNumber,
					errorCode
			);
		}
	}

	/**
	 * Periodically purges old terminal ({@code SENT} and {@code DEAD_LETTER}) outbox rows
	 * according to configured retention durations. Never deletes {@code PENDING} or
	 * {@code PROCESSING} rows.
	 */
	@Scheduled(fixedDelayString = "${circleup.email-outbox.cleanup-interval-ms:3600000}")
	public void scheduledCleanup() {
		if (!properties.isWorkerEnabled() || !properties.isRetentionEnabled()) {
			return;
		}
		purgeOldTerminalMessages();
	}

	/**
	 * Deletes {@code SENT} and {@code DEAD_LETTER} rows older than their configured retention
	 * windows. Returns total rows deleted. Never touches {@code PENDING} or {@code PROCESSING}.
	 */
	public int purgeOldTerminalMessages() {
		if (!properties.isRetentionEnabled()) {
			return 0;
		}
		Instant now = now();
		Duration sentRetention = positiveOrDefault(properties.getSentRetention(), Duration.ofDays(30));
		Duration deadLetterRetention = positiveOrDefault(properties.getDeadLetterRetention(), Duration.ofDays(90));

		Instant sentCutoff = now.minus(sentRetention);
		Instant deadLetterCutoff = now.minus(deadLetterRetention);

		Integer deletedSent = requiresNewTx.execute(status ->
				outboxRepository.deleteTerminalMessagesOlderThan(EmailOutboxStatus.SENT, sentCutoff)
		);
		Integer deletedDead = requiresNewTx.execute(status ->
				outboxRepository.deleteTerminalMessagesOlderThan(EmailOutboxStatus.DEAD_LETTER, deadLetterCutoff)
		);
		int sentCount = deletedSent == null ? 0 : deletedSent;
		int deadCount = deletedDead == null ? 0 : deletedDead;
		if (sentCount > 0 || deadCount > 0) {
			log.info("Purged old email outbox rows (sent={}, deadLetter={})", sentCount, deadCount);
		}
		return sentCount + deadCount;
	}

	static boolean isPermanentFailure(RuntimeException ex) {
		return ex instanceof OutboxPayloadException
				|| ex instanceof UnsupportedOutboxMessageException;
	}

	private static String sanitizeErrorCode(String errorCode) {
		if (errorCode == null || errorCode.isBlank()) {
			return "UNKNOWN_ERROR";
		}
		return errorCode.length() > 128 ? errorCode.substring(0, 128) : errorCode;
	}

	private Duration computeBackoff(int attemptNumber) {
		Duration initial = positiveOrDefault(properties.getInitialBackoff(), Duration.ofSeconds(30));
		Duration max = positiveOrDefault(properties.getMaxBackoff(), Duration.ofHours(1));
		long initialMillis = initial.toMillis();
		long maxMillis = Math.max(initialMillis, max.toMillis());

		long delayMillis = initialMillis;
		for (int i = 1; i < attemptNumber; i++) {
			if (delayMillis >= maxMillis / 2) {
				return Duration.ofMillis(maxMillis);
			}
			delayMillis *= 2;
		}
		return Duration.ofMillis(Math.min(delayMillis, maxMillis));
	}

	private Instant now() {
		return clock.instant().truncatedTo(ChronoUnit.MICROS);
	}

	private static Duration positiveOrDefault(Duration value, Duration fallback) {
		if (value == null || value.isZero() || value.isNegative()) {
			return fallback;
		}
		return value;
	}

	private record ClaimedMessage(
			UUID id,
			EmailOutboxType type,
			String recipientEmail,
			String encryptedPayload,
			Instant expiresAt,
			int attemptCount,
			int maxAttempts,
			String claimToken
	) {
	}
}
