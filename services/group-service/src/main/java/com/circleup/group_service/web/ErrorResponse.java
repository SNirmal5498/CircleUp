package com.circleup.group_service.web;

import java.time.Instant;
import java.util.List;

/**
 * JSON error envelope aligned with ADR 0001 Section 7.2.
 */
public record ErrorResponse(
		Instant timestamp,
		int status,
		String error,
		String code,
		String message,
		String path,
		List<FieldErrorItem> details,
		String correlationId
) {

	public ErrorResponse {
		details = details == null ? List.of() : List.copyOf(details);
	}

	public ErrorResponse(
			Instant timestamp,
			int status,
			String error,
			String code,
			String message,
			String path,
			List<FieldErrorItem> details
	) {
		this(timestamp, status, error, code, message, path, details, null);
	}

	public record FieldErrorItem(String field, String message) {
	}
}
