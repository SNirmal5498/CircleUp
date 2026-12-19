package com.circleup.auth.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/**
 * Immutable security audit log record stored in auth.audit_logs.
 * Must never contain passwords, hashes, JWTs, refresh tokens, verification/reset tokens, or secrets.
 */
@Entity
@Table(name = "audit_logs", schema = "auth")
public class AuthAuditLog {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	@Column(name = "id", nullable = false, updatable = false)
	private UUID id;

	@Column(name = "user_id", updatable = false)
	private UUID userId;

	@Enumerated(EnumType.STRING)
	@Column(name = "event_type", nullable = false, length = 64, updatable = false)
	private AuthAuditEventType eventType;

	@Enumerated(EnumType.STRING)
	@Column(name = "outcome", nullable = false, length = 16, updatable = false)
	private AuthAuditOutcome outcome;

	@Column(name = "event_timestamp", nullable = false, updatable = false)
	private Instant eventTimestamp;

	@Column(name = "correlation_id", length = 128, updatable = false)
	private String correlationId;

	@Column(name = "source_ip", length = 64, updatable = false)
	private String sourceIp;

	@Column(name = "user_agent", length = 255, updatable = false)
	private String userAgent;

	@Column(name = "metadata", length = 1024, updatable = false)
	private String metadata;

	protected AuthAuditLog() {
	}

	public AuthAuditLog(
			UUID userId,
			AuthAuditEventType eventType,
			AuthAuditOutcome outcome,
			Instant eventTimestamp,
			String correlationId,
			String sourceIp,
			String userAgent,
			String metadata
	) {
		this.userId = userId;
		this.eventType = eventType;
		this.outcome = outcome;
		this.eventTimestamp = eventTimestamp;
		this.correlationId = correlationId;
		this.sourceIp = sourceIp;
		this.userAgent = userAgent;
		this.metadata = metadata;
	}

	@PrePersist
	void onCreate() {
		if (eventTimestamp == null) {
			eventTimestamp = Instant.now();
		}
	}

	public UUID getId() {
		return id;
	}

	public UUID getUserId() {
		return userId;
	}

	public AuthAuditEventType getEventType() {
		return eventType;
	}

	public AuthAuditOutcome getOutcome() {
		return outcome;
	}

	public Instant getEventTimestamp() {
		return eventTimestamp;
	}

	public String getCorrelationId() {
		return correlationId;
	}

	public String getSourceIp() {
		return sourceIp;
	}

	public String getUserAgent() {
		return userAgent;
	}

	public String getMetadata() {
		return metadata;
	}
}
