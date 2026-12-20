package com.circleup.auth.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Persistent transactional email outbox record stored in {@code auth.email_outbox}.
 * Sensitive action URLs are stored encrypted in {@code encrypted_payload} and wiped to NULL
 * as soon as the message reaches {@link EmailOutboxStatus#SENT} or
 * {@link EmailOutboxStatus#DEAD_LETTER}.
 */
@Entity
@Table(name = "email_outbox", schema = "auth")
public class EmailOutboxMessage {

	@Id
	@Column(name = "id", nullable = false, updatable = false)
	private UUID id;

	@Enumerated(EnumType.STRING)
	@Column(name = "email_type", nullable = false, length = 64, updatable = false)
	private EmailOutboxType emailType;

	@Column(name = "recipient_email", nullable = false, length = 255, updatable = false)
	private String recipientEmail;

	@Column(name = "encrypted_payload", columnDefinition = "TEXT")
	private String encryptedPayload;

	@Column(name = "expires_at", nullable = false, updatable = false)
	private Instant expiresAt;

	@Enumerated(EnumType.STRING)
	@Column(name = "status", nullable = false, length = 32)
	private EmailOutboxStatus status;

	@Column(name = "attempt_count", nullable = false)
	private int attemptCount;

	@Column(name = "max_attempts", nullable = false, updatable = false)
	private int maxAttempts;

	@Column(name = "next_attempt_at", nullable = false)
	private Instant nextAttemptAt;

	@Column(name = "locked_until")
	private Instant lockedUntil;

	@Column(name = "claim_token", length = 64)
	private String claimToken;

	@Column(name = "last_error_code", length = 128)
	private String lastErrorCode;

	@Column(name = "sent_at")
	private Instant sentAt;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	protected EmailOutboxMessage() {
	}

	public EmailOutboxMessage(
			EmailOutboxType emailType,
			String recipientEmail,
			String encryptedPayload,
			Instant expiresAt,
			int maxAttempts,
			Instant now
	) {
		this.id = UUID.randomUUID();
		this.emailType = Objects.requireNonNull(emailType, "emailType must not be null");
		this.recipientEmail = Objects.requireNonNull(recipientEmail, "recipientEmail must not be null");
		this.encryptedPayload = Objects.requireNonNull(encryptedPayload, "encryptedPayload must not be null");
		this.expiresAt = Objects.requireNonNull(expiresAt, "expiresAt must not be null");
		this.status = EmailOutboxStatus.PENDING;
		this.attemptCount = 0;
		this.maxAttempts = maxAttempts;
		this.nextAttemptAt = Objects.requireNonNull(now, "now must not be null");
		this.createdAt = now;
		this.updatedAt = now;
	}

	public UUID getId() {
		return id;
	}

	public EmailOutboxType getEmailType() {
		return emailType;
	}

	public String getRecipientEmail() {
		return recipientEmail;
	}

	public String getEncryptedPayload() {
		return encryptedPayload;
	}

	public Instant getExpiresAt() {
		return expiresAt;
	}

	public EmailOutboxStatus getStatus() {
		return status;
	}

	public int getAttemptCount() {
		return attemptCount;
	}

	public int getMaxAttempts() {
		return maxAttempts;
	}

	public Instant getNextAttemptAt() {
		return nextAttemptAt;
	}

	public Instant getLockedUntil() {
		return lockedUntil;
	}

	public String getClaimToken() {
		return claimToken;
	}

	public String getLastErrorCode() {
		return lastErrorCode;
	}

	public Instant getSentAt() {
		return sentAt;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public Instant getUpdatedAt() {
		return updatedAt;
	}

	public void markSent(Instant now) {
		this.status = EmailOutboxStatus.SENT;
		this.sentAt = now;
		this.encryptedPayload = null;
		this.lockedUntil = null;
		this.claimToken = null;
		this.lastErrorCode = null;
		this.updatedAt = now;
	}

	public void markRetry(String errorCode, Instant nextAttemptAt, Instant now) {
		this.attemptCount += 1;
		this.status = EmailOutboxStatus.PENDING;
		this.lastErrorCode = truncateErrorCode(errorCode);
		this.nextAttemptAt = nextAttemptAt;
		this.lockedUntil = null;
		this.claimToken = null;
		this.updatedAt = now;
	}

	public void markDeadLetter(String errorCode, Instant now) {
		this.attemptCount += 1;
		this.status = EmailOutboxStatus.DEAD_LETTER;
		this.lastErrorCode = truncateErrorCode(errorCode);
		this.encryptedPayload = null;
		this.lockedUntil = null;
		this.claimToken = null;
		this.updatedAt = now;
	}

	private static String truncateErrorCode(String errorCode) {
		if (errorCode == null || errorCode.isBlank()) {
			return "UNKNOWN_ERROR";
		}
		return errorCode.length() > 128 ? errorCode.substring(0, 128) : errorCode;
	}
}
