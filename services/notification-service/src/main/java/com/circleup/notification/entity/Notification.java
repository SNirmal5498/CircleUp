package com.circleup.notification.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "notifications", schema = "notification_service")
public class Notification {

	@Id
	@Column(name = "id", nullable = false, updatable = false)
	private UUID id;

	@Column(name = "recipient_user_id", nullable = false, updatable = false)
	private UUID recipientUserId;

	@Column(name = "actor_user_id", updatable = false)
	private UUID actorUserId;

	@Enumerated(EnumType.STRING)
	@Column(name = "type", nullable = false, length = 64, updatable = false)
	private NotificationType type;

	@Column(name = "title", nullable = false, length = 160, updatable = false)
	private String title;

	@Column(name = "body", nullable = false, length = 500, updatable = false)
	private String body;

	@Enumerated(EnumType.STRING)
	@Column(name = "reference_type", length = 32, updatable = false)
	private NotificationReferenceType referenceType;

	@Column(name = "reference_id", updatable = false)
	private UUID referenceId;

	@Column(name = "group_id", updatable = false)
	private UUID groupId;

	@Column(name = "dedup_key", length = 180, unique = true, updatable = false)
	private String dedupKey;

	@Column(name = "is_read", nullable = false)
	private boolean read;

	@Column(name = "read_at")
	private Instant readAt;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected Notification() {
	}

	public Notification(
			UUID id,
			UUID recipientUserId,
			UUID actorUserId,
			NotificationType type,
			String title,
			String body,
			NotificationReferenceType referenceType,
			UUID referenceId,
			UUID groupId,
			String dedupKey,
			Instant createdAt
	) {
		this.id = id;
		this.recipientUserId = recipientUserId;
		this.actorUserId = actorUserId;
		this.type = type;
		this.title = title;
		this.body = body;
		this.referenceType = referenceType;
		this.referenceId = referenceId;
		this.groupId = groupId;
		this.dedupKey = dedupKey;
		this.read = false;
		this.readAt = null;
		this.createdAt = createdAt;
	}

	public void markAsRead(Instant now) {
		if (!this.read) {
			this.read = true;
			this.readAt = now;
		}
	}

	public UUID getId() {
		return id;
	}

	public UUID getRecipientUserId() {
		return recipientUserId;
	}

	public UUID getActorUserId() {
		return actorUserId;
	}

	public NotificationType getType() {
		return type;
	}

	public String getTitle() {
		return title;
	}

	public String getBody() {
		return body;
	}

	public NotificationReferenceType getReferenceType() {
		return referenceType;
	}

	public UUID getReferenceId() {
		return referenceId;
	}

	public UUID getGroupId() {
		return groupId;
	}

	public String getDedupKey() {
		return dedupKey;
	}

	public boolean isRead() {
		return read;
	}

	public Instant getReadAt() {
		return readAt;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}
}
