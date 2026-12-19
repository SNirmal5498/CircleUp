package com.circleup.media.controller;

import com.circleup.media.client.GroupMembershipUnavailableException;
import com.circleup.media.security.ApiErrorResponse;
import com.circleup.media.security.ApiErrorResponse.ApiErrorDetail;
import com.circleup.media.service.GroupAccessDeniedException;
import com.circleup.media.service.InvalidRequestException;
import com.circleup.media.service.ResourceConflictException;
import com.circleup.media.service.ResourceNotFoundException;
import com.circleup.media.storage.MediaStorageUnavailableException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.time.Instant;
import java.util.Collections;
import java.util.List;

/**
 * Translates controller and service exceptions into ADR 0001 ApiErrorResponse payloads.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

	private static final String HEADER_REQUEST_ID = "X-Request-Id";

	@ExceptionHandler(MethodArgumentNotValidException.class)
	public ResponseEntity<ApiErrorResponse> handleValidation(
			MethodArgumentNotValidException ex,
			HttpServletRequest request
	) {
		List<ApiErrorDetail> details = ex.getBindingResult().getFieldErrors().stream()
				.map(error -> new ApiErrorDetail(error.getField(), error.getDefaultMessage()))
				.toList();
		return buildResponse(
				HttpStatus.BAD_REQUEST,
				"VALIDATION_ERROR",
				"Request validation failed.",
				request,
				details
		);
	}

	@ExceptionHandler(InvalidRequestException.class)
	public ResponseEntity<ApiErrorResponse> handleInvalidRequest(
			InvalidRequestException ex,
			HttpServletRequest request
	) {
		return buildResponse(
				HttpStatus.BAD_REQUEST,
				"VALIDATION_ERROR",
				ex.getMessage(),
				request,
				ex.getDetails()
		);
	}

	@ExceptionHandler(HttpMessageNotReadableException.class)
	public ResponseEntity<ApiErrorResponse> handleUnreadableBody(
			HttpMessageNotReadableException ex,
			HttpServletRequest request
	) {
		return buildResponse(
				HttpStatus.BAD_REQUEST,
				"INVALID_REQUEST_BODY",
				"Malformed request body or invalid field value.",
				request,
				Collections.emptyList()
		);
	}

	@ExceptionHandler(MethodArgumentTypeMismatchException.class)
	public ResponseEntity<ApiErrorResponse> handleTypeMismatch(
			MethodArgumentTypeMismatchException ex,
			HttpServletRequest request
	) {
		return buildResponse(
				HttpStatus.BAD_REQUEST,
				"INVALID_PARAMETER",
				"Invalid value for parameter '" + ex.getName() + "'.",
				request,
				Collections.emptyList()
		);
	}

	@ExceptionHandler(AuthenticationException.class)
	public ResponseEntity<ApiErrorResponse> handleAuthentication(
			AuthenticationException ex,
			HttpServletRequest request
	) {
		return buildResponse(
				HttpStatus.UNAUTHORIZED,
				"UNAUTHORIZED",
				"Authentication is required to access this resource.",
				request,
				Collections.emptyList()
		);
	}

	@ExceptionHandler(GroupAccessDeniedException.class)
	public ResponseEntity<ApiErrorResponse> handleGroupAccessDenied(
			GroupAccessDeniedException ex,
			HttpServletRequest request
	) {
		return buildResponse(
				HttpStatus.FORBIDDEN,
				"FORBIDDEN",
				ex.getMessage() != null && !ex.getMessage().isBlank()
						? ex.getMessage()
						: "You do not have permission to access this resource.",
				request,
				Collections.emptyList()
		);
	}

	@ExceptionHandler(AccessDeniedException.class)
	public ResponseEntity<ApiErrorResponse> handleAccessDenied(
			AccessDeniedException ex,
			HttpServletRequest request
	) {
		return buildResponse(
				HttpStatus.FORBIDDEN,
				"FORBIDDEN",
				"You do not have permission to access this resource.",
				request,
				Collections.emptyList()
		);
	}

	@ExceptionHandler(ResourceNotFoundException.class)
	public ResponseEntity<ApiErrorResponse> handleNotFound(
			ResourceNotFoundException ex,
			HttpServletRequest request
	) {
		return buildResponse(
				HttpStatus.NOT_FOUND,
				"RESOURCE_NOT_FOUND",
				ex.getMessage(),
				request,
				Collections.emptyList()
		);
	}

	@ExceptionHandler(ResourceConflictException.class)
	public ResponseEntity<ApiErrorResponse> handleConflict(
			ResourceConflictException ex,
			HttpServletRequest request
	) {
		return buildResponse(
				HttpStatus.CONFLICT,
				"CONFLICT",
				ex.getMessage(),
				request,
				Collections.emptyList()
		);
	}

	@ExceptionHandler(GroupMembershipUnavailableException.class)
	public ResponseEntity<ApiErrorResponse> handleMembershipUnavailable(
			GroupMembershipUnavailableException ex,
			HttpServletRequest request
	) {
		return buildResponse(
				HttpStatus.SERVICE_UNAVAILABLE,
				"GROUP_MEMBERSHIP_UNAVAILABLE",
				ex.getMessage(),
				request,
				Collections.emptyList()
		);
	}

	@ExceptionHandler(MediaStorageUnavailableException.class)
	public ResponseEntity<ApiErrorResponse> handleStorageUnavailable(
			MediaStorageUnavailableException ex,
			HttpServletRequest request
	) {
		return buildResponse(
				HttpStatus.SERVICE_UNAVAILABLE,
				"MEDIA_STORAGE_UNAVAILABLE",
				ex.getMessage(),
				request,
				Collections.emptyList()
		);
	}

	@ExceptionHandler(Exception.class)
	public ResponseEntity<ApiErrorResponse> handleUnexpected(
			Exception ex,
			HttpServletRequest request
	) {
		return buildResponse(
				HttpStatus.INTERNAL_SERVER_ERROR,
				"INTERNAL_SERVER_ERROR",
				"An unexpected error occurred.",
				request,
				Collections.emptyList()
		);
	}

	private ResponseEntity<ApiErrorResponse> buildResponse(
			HttpStatus status,
			String code,
			String message,
			HttpServletRequest request,
			List<ApiErrorDetail> details
	) {
		String correlationId = request.getHeader(HEADER_REQUEST_ID);
		if (correlationId != null && correlationId.isBlank()) {
			correlationId = null;
		}
		ApiErrorResponse body = new ApiErrorResponse(
				Instant.now(),
				status.value(),
				status.getReasonPhrase(),
				code,
				message,
				request.getRequestURI(),
				details,
				correlationId
		);
		return ResponseEntity.status(status).body(body);
	}
}
