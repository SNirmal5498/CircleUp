package com.circleup.report.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "moderation_actions", schema = "report_service")
public class ModerationAction {

	@Id
	@Column(name = "id", nullable = false, updatable = false)
	private UUID id;

	@Column(name = "report_id", nullable = false, updatable = false)
	private UUID reportId;

	@Column(name = "actor_user_id", nullable = false, updatable = false)
	private UUID actorUserId;

	@Enumerated(EnumType.STRING)
	@Column(name = "action_type", nullable = false, length = 24, updatable = false)
	private ModerationActionType actionType;

	@Enumerated(EnumType.STRING)
	@Column(name = "from_status", length = 16, updatable = false)
	private ReportStatus fromStatus;

	@Enumerated(EnumType.STRING)
	@Column(name = "to_status", nullable = false, length = 16, updatable = false)
	private ReportStatus toStatus;

	@Column(name = "note", length = 1000, updatable = false)
	private String note;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected ModerationAction() {
	}

	public ModerationAction(
			UUID id,
			UUID reportId,
			UUID actorUserId,
			ModerationActionType actionType,
			ReportStatus fromStatus,
			ReportStatus toStatus,
			String note,
			Instant now
	) {
		this.id = id;
		this.reportId = reportId;
		this.actorUserId = actorUserId;
		this.actionType = actionType;
		this.fromStatus = fromStatus;
		this.toStatus = toStatus;
		this.note = note;
		this.createdAt = now;
	}

	@PrePersist
	void onPrePersist() {
		if (createdAt == null) createdAt = Instant.now();
	}

	public UUID getId() { return id; }
	public UUID getReportId() { return reportId; }
	public UUID getActorUserId() { return actorUserId; }
	public ModerationActionType getActionType() { return actionType; }
	public ReportStatus getFromStatus() { return fromStatus; }
	public ReportStatus getToStatus() { return toStatus; }
	public String getNote() { return note; }
	public Instant getCreatedAt() { return createdAt; }
}
