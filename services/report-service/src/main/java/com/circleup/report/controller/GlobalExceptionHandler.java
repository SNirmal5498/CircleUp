package com.circleup.report.controller;

import com.circleup.report.security.ApiErrorResponse;
import com.circleup.report.service.BadRequestException;
import com.circleup.report.service.RateLimitExceededException;
import com.circleup.report.service.RateLimiterUnavailableException;
import com.circleup.report.service.ReportAccessDeniedException;
import com.circleup.report.service.ResourceConflictException;
import com.circleup.report.service.ResourceNotFoundException;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.time.Instant;
import java.util.Collections;
import java.util.List;

@RestControllerAdvice
public class GlobalExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);
	private static final String HEADER_REQUEST_ID = "X-Request-Id";

	@ExceptionHandler({ReportAccessDeniedException.class, AccessDeniedException.class})
	public ResponseEntity<ApiErrorResponse> handleForbidden(RuntimeException ex, HttpServletRequest req) {
		return build(HttpStatus.FORBIDDEN, "FORBIDDEN", "You do not have permission to access this resource.", req, Collections.emptyList());
	}

	@ExceptionHandler(ResourceNotFoundException.class)
	public ResponseEntity<ApiErrorResponse> handleNotFound(ResourceNotFoundException ex, HttpServletRequest req) {
		return build(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", ex.getMessage(), req, Collections.emptyList());
	}

	@ExceptionHandler(ResourceConflictException.class)
	public ResponseEntity<ApiErrorResponse> handleConflict(ResourceConflictException ex, HttpServletRequest req) {
		return build(HttpStatus.CONFLICT, "CONFLICT", ex.getMessage(), req, Collections.emptyList());
	}

	@ExceptionHandler(RateLimitExceededException.class)
	public ResponseEntity<ApiErrorResponse> handleRateLimit(RateLimitExceededException ex, HttpServletRequest req) {
		return build(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMIT_EXCEEDED", ex.getMessage(), req, Collections.emptyList());
	}

	@ExceptionHandler(RateLimiterUnavailableException.class)
	public ResponseEntity<ApiErrorResponse> handleRateLimiterUnavailable(RateLimiterUnavailableException ex, HttpServletRequest req) {
		return build(HttpStatus.SERVICE_UNAVAILABLE, "RATE_LIMITER_UNAVAILABLE", ex.getMessage(), req, Collections.emptyList());
	}

	@ExceptionHandler(BadRequestException.class)
	public ResponseEntity<ApiErrorResponse> handleBadRequest(BadRequestException ex, HttpServletRequest req) {
		return build(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", ex.getMessage(), req, Collections.emptyList());
	}

	@ExceptionHandler(MethodArgumentNotValidException.class)
	public ResponseEntity<ApiErrorResponse> handleValidation(MethodArgumentNotValidException ex, HttpServletRequest req) {
		List<ApiErrorResponse.ApiErrorDetail> details = ex.getBindingResult().getFieldErrors().stream()
				.map(err -> new ApiErrorResponse.ApiErrorDetail(err.getField(), err.getDefaultMessage()))
				.toList();
		return build(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Request validation failed.", req, details);
	}

	@ExceptionHandler(MethodArgumentTypeMismatchException.class)
	public ResponseEntity<ApiErrorResponse> handleTypeMismatch(MethodArgumentTypeMismatchException ex, HttpServletRequest req) {
		return build(HttpStatus.BAD_REQUEST, "INVALID_ARGUMENT", "Invalid request parameter format.", req, Collections.emptyList());
	}

	@ExceptionHandler(HttpMessageNotReadableException.class)
	public ResponseEntity<ApiErrorResponse> handleUnreadableBody(HttpMessageNotReadableException ex, HttpServletRequest req) {
		return build(
				HttpStatus.BAD_REQUEST,
				"INVALID_REQUEST_BODY",
				"Request body is invalid or contains an unsupported value.",
				req,
				Collections.emptyList()
		);
	}

	@ExceptionHandler(DataIntegrityViolationException.class)
	public ResponseEntity<ApiErrorResponse> handleDataIntegrity(DataIntegrityViolationException ex, HttpServletRequest req) {
		log.warn("Database integrity conflict on path={}", req.getRequestURI());
		return build(HttpStatus.CONFLICT, "CONFLICT", "The request conflicted with the current resource state.", req, Collections.emptyList());
	}

	@ExceptionHandler(Exception.class)
	public ResponseEntity<ApiErrorResponse> handleUnexpected(Exception ex, HttpServletRequest req) {
		log.error("Unhandled exception on path={} ({})", req.getRequestURI(), ex.getClass().getSimpleName());
		return build(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "An unexpected error occurred.", req, Collections.emptyList());
	}

	private ResponseEntity<ApiErrorResponse> build(
			HttpStatus status,
			String code,
			String message,
			HttpServletRequest req,
			List<ApiErrorResponse.ApiErrorDetail> details
	) {
		String correlationId = req.getHeader(HEADER_REQUEST_ID);
		if (correlationId != null && correlationId.isBlank()) {
			correlationId = null;
		}
		return ResponseEntity.status(status).body(new ApiErrorResponse(
				Instant.now(),
				status.value(),
				status.getReasonPhrase(),
				code,
				message,
				req.getRequestURI(),
				details,
				correlationId
		));
	}
}
