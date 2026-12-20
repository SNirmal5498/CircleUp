package com.circleup.auth.exception;

import com.circleup.auth.dto.ApiErrorResponse;
import com.circleup.auth.dto.ApiErrorResponse.FieldErrorDetail;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.List;

/**
 * Translates validation and authentication exceptions into ADR 0001 ApiErrorResponse payloads.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

	private final ApiErrorResponseFactory errorResponseFactory;

	public GlobalExceptionHandler(ApiErrorResponseFactory errorResponseFactory) {
		this.errorResponseFactory = errorResponseFactory;
	}

	@ExceptionHandler(MethodArgumentNotValidException.class)
	public ResponseEntity<ApiErrorResponse> handleValidation(
			MethodArgumentNotValidException ex,
			HttpServletRequest request
	) {
		List<FieldErrorDetail> details = ex.getBindingResult().getFieldErrors().stream()
				.map(fieldError -> new FieldErrorDetail(
						fieldError.getField(),
						fieldError.getDefaultMessage() != null ? fieldError.getDefaultMessage() : "Invalid value"
				))
				.toList();

		return buildResponse(
				HttpStatus.BAD_REQUEST,
				"VALIDATION_ERROR",
				"Request validation failed.",
				request,
				details
		);
	}

	@ExceptionHandler(HttpMessageNotReadableException.class)
	public ResponseEntity<ApiErrorResponse> handleUnreadableBody(
			HttpMessageNotReadableException ex,
			HttpServletRequest request
	) {
		return buildResponse(
				HttpStatus.BAD_REQUEST,
				"MALFORMED_REQUEST",
				"Request body is missing or malformed.",
				request,
				List.of()
		);
	}

	@ExceptionHandler(DuplicateEmailException.class)
	public ResponseEntity<ApiErrorResponse> handleDuplicateEmail(
			DuplicateEmailException ex,
			HttpServletRequest request
	) {
		return buildResponse(
				HttpStatus.CONFLICT,
				"EMAIL_ALREADY_EXISTS",
				ex.getMessage(),
				request,
				List.of()
		);
	}

	@ExceptionHandler(InvalidCredentialsException.class)
	public ResponseEntity<ApiErrorResponse> handleInvalidCredentials(
			InvalidCredentialsException ex,
			HttpServletRequest request
	) {
		return buildResponse(
				HttpStatus.UNAUTHORIZED,
				"INVALID_CREDENTIALS",
				ex.getMessage(),
				request,
				List.of()
		);
	}

	@ExceptionHandler(AccountDisabledException.class)
	public ResponseEntity<ApiErrorResponse> handleAccountDisabled(
			AccountDisabledException ex,
			HttpServletRequest request
	) {
		return buildResponse(
				HttpStatus.FORBIDDEN,
				"ACCOUNT_DISABLED",
				ex.getMessage(),
				request,
				List.of()
		);
	}

	@ExceptionHandler(InvalidRefreshTokenException.class)
	public ResponseEntity<ApiErrorResponse> handleInvalidRefreshToken(
			InvalidRefreshTokenException ex,
			HttpServletRequest request
	) {
		return buildResponse(
				HttpStatus.UNAUTHORIZED,
				InvalidRefreshTokenException.ERROR_CODE,
				ex.getMessage(),
				request,
				List.of()
		);
	}

	@ExceptionHandler(InvalidPasswordChangeException.class)
	public ResponseEntity<ApiErrorResponse> handleInvalidPasswordChange(
			InvalidPasswordChangeException ex,
			HttpServletRequest request
	) {
		return buildResponse(
				HttpStatus.BAD_REQUEST,
				InvalidPasswordChangeException.ERROR_CODE,
				ex.getMessage(),
				request,
				List.of()
		);
	}

	@ExceptionHandler(InvalidVerificationTokenException.class)
	public ResponseEntity<ApiErrorResponse> handleInvalidVerificationToken(
			InvalidVerificationTokenException ex,
			HttpServletRequest request
	) {
		return buildResponse(
				HttpStatus.BAD_REQUEST,
				InvalidVerificationTokenException.ERROR_CODE,
				ex.getMessage(),
				request,
				List.of()
		);
	}

	@ExceptionHandler(InvalidPasswordResetTokenException.class)
	public ResponseEntity<ApiErrorResponse> handleInvalidPasswordResetToken(
			InvalidPasswordResetTokenException ex,
			HttpServletRequest request
	) {
		return buildResponse(
				HttpStatus.BAD_REQUEST,
				InvalidPasswordResetTokenException.ERROR_CODE,
				ex.getMessage(),
				request,
				List.of()
		);
	}

	@ExceptionHandler(EmailDeliveryException.class)
	public ResponseEntity<ApiErrorResponse> handleEmailDelivery(
			EmailDeliveryException ex,
			HttpServletRequest request
	) {
		log.error("Email delivery failure for {} {} ({})",
				request.getMethod(), request.getRequestURI(), ex.getClass().getSimpleName());
		return buildResponse(
				HttpStatus.SERVICE_UNAVAILABLE,
				EmailDeliveryException.ERROR_CODE,
				"Unable to send verification email right now. Please try again later.",
				request,
				List.of()
		);
	}

	@ExceptionHandler(ForbiddenOriginException.class)
	public ResponseEntity<ApiErrorResponse> handleForbiddenOrigin(
			ForbiddenOriginException ex,
			HttpServletRequest request
	) {
		return buildResponse(
				HttpStatus.FORBIDDEN,
				ForbiddenOriginException.ERROR_CODE,
				ex.getMessage(),
				request,
				List.of()
		);
	}

	@ExceptionHandler(RefreshTokenServiceUnavailableException.class)
	public ResponseEntity<ApiErrorResponse> handleRefreshTokenUnavailable(
			RefreshTokenServiceUnavailableException ex,
			HttpServletRequest request
	) {
		ApiErrorResponse body = errorResponseFactory.create(
				HttpStatus.SERVICE_UNAVAILABLE,
				RefreshTokenServiceUnavailableException.ERROR_CODE,
				ex.getMessage(),
				request,
				List.of()
		);
		return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
				.header(HttpHeaders.RETRY_AFTER, String.valueOf(ex.getRetryAfterSeconds()))
				.body(body);
	}

	@ExceptionHandler(RateLimitExceededException.class)
	public ResponseEntity<ApiErrorResponse> handleRateLimitExceeded(
			RateLimitExceededException ex,
			HttpServletRequest request
	) {
		ApiErrorResponse body = errorResponseFactory.create(
				HttpStatus.TOO_MANY_REQUESTS,
				ex.getErrorCode(),
				ex.getMessage(),
				request,
				List.of()
		);
		return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
				.header(HttpHeaders.RETRY_AFTER, String.valueOf(ex.getRetryAfterSeconds()))
				.body(body);
	}

	@ExceptionHandler(RateLimitServiceUnavailableException.class)
	public ResponseEntity<ApiErrorResponse> handleRateLimitServiceUnavailable(
			RateLimitServiceUnavailableException ex,
			HttpServletRequest request
	) {
		ApiErrorResponse body = errorResponseFactory.create(
				HttpStatus.SERVICE_UNAVAILABLE,
				RateLimitServiceUnavailableException.ERROR_CODE,
				ex.getMessage(),
				request,
				List.of()
		);
		return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
				.header(HttpHeaders.RETRY_AFTER, String.valueOf(ex.getRetryAfterSeconds()))
				.body(body);
	}

	@ExceptionHandler(UserNotFoundException.class)
	public ResponseEntity<ApiErrorResponse> handleUserNotFound(
			UserNotFoundException ex,
			HttpServletRequest request
	) {
		return buildResponse(
				HttpStatus.NOT_FOUND,
				UserNotFoundException.ERROR_CODE,
				ex.getMessage(),
				request,
				List.of()
		);
	}

	@ExceptionHandler(AdminOperationNotAllowedException.class)
	public ResponseEntity<ApiErrorResponse> handleAdminOperationNotAllowed(
			AdminOperationNotAllowedException ex,
			HttpServletRequest request
	) {
		return buildResponse(
				HttpStatus.CONFLICT,
				AdminOperationNotAllowedException.ERROR_CODE,
				ex.getMessage(),
				request,
				List.of()
		);
	}

	@ExceptionHandler(InvalidAdminRequestException.class)
	public ResponseEntity<ApiErrorResponse> handleInvalidAdminRequest(
			InvalidAdminRequestException ex,
			HttpServletRequest request
	) {
		return buildResponse(
				HttpStatus.BAD_REQUEST,
				InvalidAdminRequestException.ERROR_CODE,
				ex.getMessage(),
				request,
				List.of()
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
				List.of()
		);
	}

	@ExceptionHandler(NoResourceFoundException.class)
	public ResponseEntity<ApiErrorResponse> handleNotFound(
			NoResourceFoundException ex,
			HttpServletRequest request
	) {
		return buildResponse(
				HttpStatus.NOT_FOUND,
				"RESOURCE_NOT_FOUND",
				"The requested endpoint does not exist.",
				request,
				List.of()
		);
	}

	@ExceptionHandler(HttpRequestMethodNotSupportedException.class)
	public ResponseEntity<ApiErrorResponse> handleMethodNotAllowed(
			HttpRequestMethodNotSupportedException ex,
			HttpServletRequest request
	) {
		return buildResponse(
				HttpStatus.METHOD_NOT_ALLOWED,
				"METHOD_NOT_ALLOWED",
				"HTTP method is not supported for this endpoint.",
				request,
				List.of()
		);
	}

	@ExceptionHandler(HttpMediaTypeNotSupportedException.class)
	public ResponseEntity<ApiErrorResponse> handleUnsupportedMediaType(
			HttpMediaTypeNotSupportedException ex,
			HttpServletRequest request
	) {
		return buildResponse(
				HttpStatus.UNSUPPORTED_MEDIA_TYPE,
				"UNSUPPORTED_MEDIA_TYPE",
				"Unsupported content type.",
				request,
				List.of()
		);
	}

	@ExceptionHandler(Exception.class)
	public ResponseEntity<ApiErrorResponse> handleUnexpected(
			Exception ex,
			HttpServletRequest request
	) {
		log.error("Unhandled server exception for {} {}", request.getMethod(), request.getRequestURI(), ex);
		return buildResponse(
				HttpStatus.INTERNAL_SERVER_ERROR,
				"INTERNAL_ERROR",
				"An unexpected error occurred.",
				request,
				List.of()
		);
	}

	private ResponseEntity<ApiErrorResponse> buildResponse(
			HttpStatus status,
			String code,
			String message,
			HttpServletRequest request,
			List<FieldErrorDetail> details
	) {
		return errorResponseFactory.toResponseEntity(status, code, message, request, details);
	}
}
