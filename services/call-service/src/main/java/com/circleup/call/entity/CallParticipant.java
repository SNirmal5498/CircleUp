package com.circleup.call.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "call_participants", schema = "call_service")
public class CallParticipant {

	@Id
	@Column(name = "id", nullable = false, updatable = false)
	private UUID id;

	@Column(name = "call_id", nullable = false, updatable = false)
	private UUID callId;

	@Column(name = "user_id", nullable = false, updatable = false)
	private UUID userId;

	@Enumerated(EnumType.STRING)
	@Column(name = "status", nullable = false, length = 16)
	private ParticipantStatus status;

	@Column(name = "joined_at", nullable = false)
	private Instant joinedAt;

	@Column(name = "left_at")
	private Instant leftAt;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	protected CallParticipant() {
	}

	public CallParticipant(UUID id, UUID callId, UUID userId, Instant now) {
		this.id = id;
		this.callId = callId;
		this.userId = userId;
		this.status = ParticipantStatus.JOINED;
		this.joinedAt = now;
		this.createdAt = now;
		this.updatedAt = now;
	}

	@PrePersist
	void onPrePersist() {
		Instant now = Instant.now();
		if (createdAt == null) createdAt = now;
		if (joinedAt == null) joinedAt = now;
		if (updatedAt == null) updatedAt = now;
	}

	@PreUpdate
	void onPreUpdate() {
		updatedAt = Instant.now();
	}

	public void rejoin(Instant now) {
		this.status = ParticipantStatus.JOINED;
		this.joinedAt = now;
		this.leftAt = null;
		this.updatedAt = now;
	}

	public void leave(Instant now) {
		this.status = ParticipantStatus.LEFT;
		this.leftAt = now;
		this.updatedAt = now;
	}

	public UUID getId() { return id; }
	public UUID getCallId() { return callId; }
	public UUID getUserId() { return userId; }
	public ParticipantStatus getStatus() { return status; }
	public Instant getJoinedAt() { return joinedAt; }
	public Instant getLeftAt() { return leftAt; }
	public Instant getCreatedAt() { return createdAt; }
	public Instant getUpdatedAt() { return updatedAt; }
}
