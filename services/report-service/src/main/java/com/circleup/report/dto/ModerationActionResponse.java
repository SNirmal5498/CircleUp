package com.circleup.report.dto;

import com.circleup.report.entity.ModerationAction;
import com.circleup.report.entity.ModerationActionType;
import com.circleup.report.entity.ReportStatus;

import java.time.Instant;
import java.util.UUID;

public record ModerationActionResponse(
		UUID id,
		UUID reportId,
		UUID actorUserId,
		ModerationActionType actionType,
		ReportStatus fromStatus,
		ReportStatus toStatus,
		String note,
		Instant createdAt
) {
	public static ModerationActionResponse from(ModerationAction action) {
		return new ModerationActionResponse(
				action.getId(),
				action.getReportId(),
				action.getActorUserId(),
				action.getActionType(),
				action.getFromStatus(),
				action.getToStatus(),
				action.getNote(),
				action.getCreatedAt()
		);
	}
}
