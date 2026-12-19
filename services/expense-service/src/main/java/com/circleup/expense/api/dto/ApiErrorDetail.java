package com.circleup.expense.api.dto;

/**
 * Field-level validation error entry included in {@link ApiErrorResponse}.
 */
public record ApiErrorDetail(
		String field,
		String message) {
}
