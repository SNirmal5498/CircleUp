package com.circleup.auth.service;

import com.circleup.auth.config.EmailOutboxProperties;
import com.circleup.auth.model.EmailOutboxMessage;
import com.circleup.auth.model.EmailOutboxType;
import com.circleup.auth.repository.EmailOutboxRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

/**
 * Enqueues transactional email delivery tasks into {@code auth.email_outbox}.
 * Performs zero SMTP I/O so callers never hold database connections or row locks
 * during network delivery.
 */
@Service
public class EmailOutboxService {

	private final EmailOutboxRepository outboxRepository;
	private final EmailOutboxCryptoService cryptoService;
	private final EmailOutboxProperties properties;
	private final Clock clock;

	@Autowired
	public EmailOutboxService(
			EmailOutboxRepository outboxRepository,
			EmailOutboxCryptoService cryptoService,
			EmailOutboxProperties properties
	) {
		this(outboxRepository, cryptoService, properties, Clock.systemUTC());
	}

	public EmailOutboxService(
			EmailOutboxRepository outboxRepository,
			EmailOutboxCryptoService cryptoService,
			EmailOutboxProperties properties,
			Clock clock
	) {
		this.outboxRepository = Objects.requireNonNull(outboxRepository, "outboxRepository must not be null");
		this.cryptoService = Objects.requireNonNull(cryptoService, "cryptoService must not be null");
		this.properties = Objects.requireNonNull(properties, "properties must not be null");
		this.clock = Objects.requireNonNull(clock, "clock must not be null");
	}

	@Transactional
	public EmailOutboxMessage enqueueVerificationEmail(String recipientEmail, String verificationUrl, Instant expiresAt) {
		return enqueue(EmailOutboxType.EMAIL_VERIFICATION, recipientEmail, verificationUrl, expiresAt);
	}

	@Transactional
	public EmailOutboxMessage enqueuePasswordResetEmail(String recipientEmail, String resetUrl, Instant expiresAt) {
		return enqueue(EmailOutboxType.PASSWORD_RESET, recipientEmail, resetUrl, expiresAt);
	}

	private EmailOutboxMessage enqueue(
			EmailOutboxType type,
			String recipientEmail,
			String actionUrl,
			Instant expiresAt
	) {
		String encryptedPayload = cryptoService.encrypt(actionUrl);
		Instant now = now();
		int maxAttempts = Math.max(1, properties.getMaxAttempts());
		EmailOutboxMessage message = new EmailOutboxMessage(
				type,
				recipientEmail,
				encryptedPayload,
				expiresAt,
				maxAttempts,
				now
		);
		return outboxRepository.saveAndFlush(message);
	}

	private Instant now() {
		return clock.instant().truncatedTo(ChronoUnit.MICROS);
	}
}
