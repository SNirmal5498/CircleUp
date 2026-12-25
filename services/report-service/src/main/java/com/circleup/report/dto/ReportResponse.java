package com.circleup.report.dto;

import com.circleup.report.entity.Report;
import com.circleup.report.entity.ReportReason;
import com.circleup.report.entity.ReportStatus;
import com.circleup.report.entity.ReportTargetType;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record ReportResponse(
		UUID id,
		UUID reporterUserId,
		ReportTargetType targetType,
		UUID targetId,
		ReportReason reason,
		String description,
		ReportStatus status,
		UUID assignedAdminId,
		String resolutionNote,
		Instant resolvedAt,
		UUID resolvedByUserId,
		Instant createdAt,
		Instant updatedAt,
		List<ModerationActionResponse> moderationActions
) {
	public static ReportResponse from(Report report, List<ModerationActionResponse> actions) {
		return new ReportResponse(
				report.getId(),
				report.getReporterUserId(),
				report.getTargetType(),
				report.getTargetId(),
				report.getReason(),
				report.getDescription(),
				report.getStatus(),
				report.getAssignedAdminId(),
				report.getResolutionNote(),
				report.getResolvedAt(),
				report.getResolvedByUserId(),
				report.getCreatedAt(),
				report.getUpdatedAt(),
				actions
		);
	}
}
