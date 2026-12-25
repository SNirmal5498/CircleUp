package com.circleup.report.dto;

import com.circleup.report.entity.ReportReason;
import com.circleup.report.entity.ReportTargetType;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record CreateReportRequest(
		@NotNull(message = "targetType is required")
		ReportTargetType targetType,
		@NotNull(message = "targetId is required")
		UUID targetId,
		@NotNull(message = "reason is required")
		ReportReason reason,
		@Size(max = 1000, message = "description must not exceed 1000 characters")
		String description
) {
}
