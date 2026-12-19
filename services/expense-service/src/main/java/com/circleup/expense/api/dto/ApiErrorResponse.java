package com.circleup.expense.api.dto;

import java.time.Instant;
import java.util.List;

/**
 * Standard CircleUp error response envelope aligned with ADR 0001 conventions.
 */
public record ApiErrorResponse(
		Instant timestamp,
		int status,
		String error,
		String code,
		String message,
		String path,
		List<ApiErrorDetail> details,
		String correlationId) {
}
