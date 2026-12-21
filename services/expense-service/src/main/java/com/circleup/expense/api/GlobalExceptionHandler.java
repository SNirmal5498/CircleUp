package com.circleup.expense.api;

import com.circleup.expense.api.dto.ApiErrorDetail;
import com.circleup.expense.api.dto.ApiErrorResponse;
import com.circleup.expense.client.GroupMembershipUnavailableException;
import com.circleup.expense.security.CorrelationIdFilter;
import com.circleup.expense.service.ExpenseAccessDeniedException;
import com.circleup.expense.service.ExpenseNotFoundException;
import com.circleup.expense.service.SettlementConflictException;
import com.circleup.expense.service.SettlementNotFoundException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Translates expense domain, validation, and HTTP request errors into standard API error responses.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);
	private static final String CORRELATION_HEADER = "X-Request-Id";

	@ExceptionHandler(ExpenseNotFoundException.class)
	public ResponseEntity<ApiErrorResponse> handleExpenseNotFound(
			ExpenseNotFoundException ex,
			HttpServletRequest request) {
		return buildError(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", ex.getMessage(), request, List.of());
	}

	@ExceptionHandler(SettlementNotFoundException.class)
	public ResponseEntity<ApiErrorResponse> handleSettlementNotFound(
			SettlementNotFoundException ex,
			HttpServletRequest request) {
		return buildError(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", ex.getMessage(), request, List.of());
	}

	@ExceptionHandler(SettlementConflictException.class)
	public ResponseEntity<ApiErrorResponse> handleSettlementConflict(
			SettlementConflictException ex,
			HttpServletRequest request) {
		return buildError(HttpStatus.CONFLICT, "CONFLICT", ex.getMessage(), request, List.of());
	}

	@ExceptionHandler(ExpenseAccessDeniedException.class)
	public ResponseEntity<ApiErrorResponse> handleAccessDenied(
			ExpenseAccessDeniedException ex,
			HttpServletRequest request) {
		return buildError(HttpStatus.FORBIDDEN, "FORBIDDEN", ex.getMessage(), request, List.of());
	}

	@ExceptionHandler(GroupMembershipUnavailableException.class)
	public ResponseEntity<ApiErrorResponse> handleGroupMembershipUnavailable(
			GroupMembershipUnavailableException ex,
			HttpServletRequest request) {
		return buildError(
				HttpStatus.SERVICE_UNAVAILABLE,
				"GROUP_MEMBERSHIP_UNAVAILABLE",
				ex.getMessage(),
				request,
				List.of()
		);
	}

	@ExceptionHandler(AuthenticationException.class)
	public ResponseEntity<ApiErrorResponse> handleAuthenticationException(
			AuthenticationException ex,
			HttpServletRequest request) {
		return buildError(
				HttpStatus.UNAUTHORIZED,
				"UNAUTHORIZED",
				"Authentication is required.",
				request,
				List.of()
		);
	}

	@ExceptionHandler(AccessDeniedException.class)
	public ResponseEntity<ApiErrorResponse> handleSpringAccessDenied(
			AccessDeniedException ex,
			HttpServletRequest request) {
		return buildError(
				HttpStatus.FORBIDDEN,
				"FORBIDDEN",
				"You do not have permission to access this resource.",
				request,
				List.of()
		);
	}

	@ExceptionHandler(MethodArgumentNotValidException.class)
	public ResponseEntity<ApiErrorResponse> handleMethodArgumentNotValid(
			MethodArgumentNotValidException ex,
			HttpServletRequest request) {
		List<ApiErrorDetail> details = new ArrayList<>();
		ex.getBindingResult().getFieldErrors().forEach(fieldError ->
				details.add(new ApiErrorDetail(fieldError.getField(), fieldError.getDefaultMessage()))
		);
		ex.getBindingResult().getGlobalErrors().forEach(objectError ->
				details.add(new ApiErrorDetail(objectError.getObjectName(), objectError.getDefaultMessage()))
		);
		details.sort(Comparator.comparing(ApiErrorDetail::field)
				.thenComparing(d -> d.message() == null ? "" : d.message()));

		return buildError(
				HttpStatus.BAD_REQUEST,
				"VALIDATION_ERROR",
				"Request validation failed.",
				request,
				details
		);
	}

	@ExceptionHandler(HandlerMethodValidationException.class)
	public ResponseEntity<ApiErrorResponse> handleHandlerMethodValidation(
			HandlerMethodValidationException ex,
			HttpServletRequest request) {
		List<ApiErrorDetail> details = ex.getParameterValidationResults().stream()
				.flatMap(result -> result.getResolvableErrors().stream()
						.map(err -> new ApiErrorDetail(
								result.getMethodParameter().getParameterName(),
								err.getDefaultMessage()
						)))
				.toList();
		return buildError(
				HttpStatus.BAD_REQUEST,
				"VALIDATION_ERROR",
				"Request validation failed.",
				request,
				details
		);
	}

	@ExceptionHandler(ConstraintViolationException.class)
	public ResponseEntity<ApiErrorResponse> handleConstraintViolation(
			ConstraintViolationException ex,
			HttpServletRequest request) {
		List<ApiErrorDetail> details = ex.getConstraintViolations().stream()
				.map(violation -> new ApiErrorDetail(
						violation.getPropertyPath().toString(),
						violation.getMessage()
				))
				.sorted(Comparator.comparing(ApiErrorDetail::field)
						.thenComparing(d -> d.message() == null ? "" : d.message()))
				.toList();
		return buildError(
				HttpStatus.BAD_REQUEST,
				"VALIDATION_ERROR",
				"Request validation failed.",
				request,
				details
		);
	}

	@ExceptionHandler(IllegalArgumentException.class)
	public ResponseEntity<ApiErrorResponse> handleIllegalArgument(
			IllegalArgumentException ex,
			HttpServletRequest request) {
		return buildError(
				HttpStatus.BAD_REQUEST,
				"VALIDATION_ERROR",
				ex.getMessage(),
				request,
				List.of()
		);
	}

	@ExceptionHandler(HttpMessageNotReadableException.class)
	public ResponseEntity<ApiErrorResponse> handleUnreadableMessage(
			HttpMessageNotReadableException ex,
			HttpServletRequest request) {
		return buildError(
				HttpStatus.BAD_REQUEST,
				"MALFORMED_REQUEST",
				"Malformed JSON request body or invalid field value.",
				request,
				List.of()
		);
	}

	@ExceptionHandler(MethodArgumentTypeMismatchException.class)
	public ResponseEntity<ApiErrorResponse> handleTypeMismatch(
			MethodArgumentTypeMismatchException ex,
			HttpServletRequest request) {
		String parameterName = ex.getName();
		List<ApiErrorDetail> details = List.of(new ApiErrorDetail(parameterName, "Invalid value format"));
		return buildError(
				HttpStatus.BAD_REQUEST,
				"INVALID_PARAMETER",
				"Invalid value for parameter '" + parameterName + "'.",
				request,
				details
		);
	}

	@ExceptionHandler(MissingServletRequestParameterException.class)
	public ResponseEntity<ApiErrorResponse> handleMissingParam(
			MissingServletRequestParameterException ex,
			HttpServletRequest request) {
		List<ApiErrorDetail> details = List.of(new ApiErrorDetail(ex.getParameterName(), "Parameter is required"));
		return buildError(
				HttpStatus.BAD_REQUEST,
				"MISSING_PARAMETER",
				ex.getMessage(),
				request,
				details
		);
	}

	@ExceptionHandler(HttpRequestMethodNotSupportedException.class)
	public ResponseEntity<ApiErrorResponse> handleMethodNotSupported(
			HttpRequestMethodNotSupportedException ex,
			HttpServletRequest request) {
		return buildError(
				HttpStatus.METHOD_NOT_ALLOWED,
				"METHOD_NOT_ALLOWED",
				ex.getMessage(),
				request,
				List.of()
		);
	}

	@ExceptionHandler(NoResourceFoundException.class)
	public ResponseEntity<ApiErrorResponse> handleNoResourceFound(
			NoResourceFoundException ex,
			HttpServletRequest request) {
		return buildError(
				HttpStatus.NOT_FOUND,
				"RESOURCE_NOT_FOUND",
				"Endpoint not found.",
				request,
				List.of()
		);
	}

	@ExceptionHandler(Exception.class)
	public ResponseEntity<ApiErrorResponse> handleUnexpected(
			Exception ex,
			HttpServletRequest request) {
		log.error("Unhandled error processing {} {}", request.getMethod(), request.getRequestURI(), ex);
		return buildError(
				HttpStatus.INTERNAL_SERVER_ERROR,
				"INTERNAL_SERVER_ERROR",
				"An unexpected error occurred.",
				request,
				List.of()
		);
	}

	private ResponseEntity<ApiErrorResponse> buildError(
			HttpStatus status,
			String code,
			String message,
			HttpServletRequest request,
			List<ApiErrorDetail> details) {
		String correlationId = CorrelationIdFilter.resolveFromRequest(request);

		ApiErrorResponse body = new ApiErrorResponse(
				Instant.now(),
				status.value(),
				status.getReasonPhrase(),
				code,
				message,
				request.getRequestURI(),
				details == null ? List.of() : List.copyOf(details),
				correlationId
		);
		return ResponseEntity.status(status).body(body);
	}
}
