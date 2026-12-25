package com.circleup.report.entity;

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
@Table(name = "reports", schema = "report_service")
public class Report {

	@Id
	@Column(name = "id", nullable = false, updatable = false)
	private UUID id;

	@Column(name = "reporter_user_id", nullable = false, updatable = false)
	private UUID reporterUserId;

	@Enumerated(EnumType.STRING)
	@Column(name = "target_type", nullable = false, length = 16, updatable = false)
	private ReportTargetType targetType;

	@Column(name = "target_id", nullable = false, updatable = false)
	private UUID targetId;

	@Column(name = "active_dedup_key", unique = true, length = 128)
	private String activeDedupKey;

	@Enumerated(EnumType.STRING)
	@Column(name = "reason", nullable = false, length = 32, updatable = false)
	private ReportReason reason;

	@Column(name = "description", length = 1000, updatable = false)
	private String description;

	@Enumerated(EnumType.STRING)
	@Column(name = "status", nullable = false, length = 16)
	private ReportStatus status;

	@Column(name = "assigned_admin_id")
	private UUID assignedAdminId;

	@Column(name = "resolution_note", length = 1000)
	private String resolutionNote;

	@Column(name = "resolved_at")
	private Instant resolvedAt;

	@Column(name = "resolved_by_user_id")
	private UUID resolvedByUserId;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	protected Report() {
	}

	public Report(
			UUID id,
			UUID reporterUserId,
			ReportTargetType targetType,
			UUID targetId,
			ReportReason reason,
			String description,
			Instant now
	) {
		this.id = id;
		this.reporterUserId = reporterUserId;
		this.targetType = targetType;
		this.targetId = targetId;
		this.activeDedupKey = buildDedupKey(reporterUserId, targetType, targetId);
		this.reason = reason;
		this.description = description;
		this.status = ReportStatus.PENDING;
		this.createdAt = now;
		this.updatedAt = now;
	}

	public static String buildDedupKey(UUID reporterUserId, ReportTargetType targetType, UUID targetId) {
		return reporterUserId + ":" + targetType.name() + ":" + targetId;
	}

	@PrePersist
	void onPrePersist() {
		Instant now = Instant.now();
		if (createdAt == null) createdAt = now;
		if (updatedAt == null) updatedAt = now;
	}

	@PreUpdate
	void onPreUpdate() {
		updatedAt = Instant.now();
	}

	public void startReview(UUID adminId, Instant now) {
		this.status = ReportStatus.UNDER_REVIEW;
		this.assignedAdminId = adminId;
		this.updatedAt = now;
	}

	public void decide(UUID adminId, ReportStatus decision, String note, Instant now) {
		this.status = decision;
		this.assignedAdminId = adminId;
		this.resolutionNote = note;
		this.resolvedAt = now;
		this.resolvedByUserId = adminId;
		this.activeDedupKey = null;
		this.updatedAt = now;
	}

	public UUID getId() { return id; }
	public UUID getReporterUserId() { return reporterUserId; }
	public ReportTargetType getTargetType() { return targetType; }
	public UUID getTargetId() { return targetId; }
	public String getActiveDedupKey() { return activeDedupKey; }
	public ReportReason getReason() { return reason; }
	public String getDescription() { return description; }
	public ReportStatus getStatus() { return status; }
	public UUID getAssignedAdminId() { return assignedAdminId; }
	public String getResolutionNote() { return resolutionNote; }
	public Instant getResolvedAt() { return resolvedAt; }
	public UUID getResolvedByUserId() { return resolvedByUserId; }
	public Instant getCreatedAt() { return createdAt; }
	public Instant getUpdatedAt() { return updatedAt; }
}
