package com.circleup.notification.security;

import java.time.Instant;
import java.util.List;

/**
 * Unified CircleUp error response envelope aligned with ADR 0001 Section 7.2.
 */
public record ApiErrorResponse(
		Instant timestamp,
		int status,
		String error,
		String code,
		String message,
		String path,
		List<ApiErrorDetail> details,
		String correlationId
) {
	public record ApiErrorDetail(String field, String message) {
	}
}
