package com.circleup.media.service;

import com.circleup.media.security.ApiErrorResponse.ApiErrorDetail;

import java.util.List;

/**
 * Raised when a request fails semantic or partial-update validation.
 */
public class InvalidRequestException extends RuntimeException {

	private final List<ApiErrorDetail> details;

	public InvalidRequestException(String message, List<ApiErrorDetail> details) {
		super(message);
		this.details = details == null ? List.of() : List.copyOf(details);
	}

	public List<ApiErrorDetail> getDetails() {
		return details;
	}
}
