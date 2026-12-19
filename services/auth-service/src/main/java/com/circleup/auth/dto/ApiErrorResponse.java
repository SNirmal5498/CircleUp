package com.circleup.auth.dto;

import java.time.Instant;
import java.util.List;

/**
 * Standardized CircleUp API error response aligned with ADR 0001 Section 7.2.
 */
public record ApiErrorResponse(
		Instant timestamp,
		int status,
		String error,
		String code,
		String message,
		String path,
		List<FieldErrorDetail> details,
		String correlationId
) {

	public ApiErrorResponse {
		details = details == null ? List.of() : List.copyOf(details);
	}

	public ApiErrorResponse(
			Instant timestamp,
			int status,
			String error,
			String code,
			String message,
			String path,
			List<FieldErrorDetail> details
	) {
		this(timestamp, status, error, code, message, path, details, null);
	}

	public record FieldErrorDetail(
			String field,
			String message
	) {
	}
}
