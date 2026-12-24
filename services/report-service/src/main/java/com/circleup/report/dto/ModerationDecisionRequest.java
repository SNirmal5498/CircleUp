package com.circleup.report.dto;

import com.circleup.report.entity.ReportStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ModerationDecisionRequest(
		@NotNull(message = "decision is required")
		ReportStatus decision,
		@NotBlank(message = "resolutionNote is required")
		@Size(max = 1000, message = "resolutionNote must not exceed 1000 characters")
		String resolutionNote
) {
}
