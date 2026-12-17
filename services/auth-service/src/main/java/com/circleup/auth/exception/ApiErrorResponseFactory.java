package com.circleup.auth.exception;

import com.circleup.auth.dto.ApiErrorResponse;
import com.circleup.auth.dto.ApiErrorResponse.FieldErrorDetail;
import com.circleup.auth.security.CorrelationIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;

/**
 * Shared builder and writer for ADR 0001 ApiErrorResponse payloads across MVC and Security handlers.
 */
@Component
public class ApiErrorResponseFactory {

	private final ObjectMapper objectMapper;

	public ApiErrorResponseFactory(ObjectMapper objectMapper) {
		this.objectMapper = objectMapper;
	}

	/**
	 * Creates a standardized ApiErrorResponse with sanitized correlation ID and current UTC timestamp.
	 */
	public ApiErrorResponse create(
			HttpStatus status,
			String code,
			String message,
			HttpServletRequest request,
			List<FieldErrorDetail> details
	) {
		String correlationId = CorrelationIdFilter.resolveFromRequest(request);
		String path = request != null ? request.getRequestURI() : "";

		return new ApiErrorResponse(
				Instant.now(),
				status.value(),
				status.getReasonPhrase(),
				code,
				message,
				path,
				details,
				correlationId
		);
	}

	/**
	 * Builds a Spring MVC ResponseEntity containing an ADR 0001 ApiErrorResponse.
	 */
	public ResponseEntity<ApiErrorResponse> toResponseEntity(
			HttpStatus status,
			String code,
			String message,
			HttpServletRequest request,
			List<FieldErrorDetail> details
	) {
		return ResponseEntity.status(status).body(create(status, code, message, request, details));
	}

	/**
	 * Writes an ADR 0001 ApiErrorResponse directly to an HttpServletResponse for filter-chain handlers.
	 */
	public void writeServletResponse(
			HttpServletResponse response,
			HttpServletRequest request,
			HttpStatus status,
			String code,
			String message
	) throws IOException {
		ApiErrorResponse body = create(status, code, message, request, List.of());
		byte[] payload = objectMapper.writeValueAsBytes(body);

		response.setStatus(status.value());
		response.setContentType(MediaType.APPLICATION_JSON_VALUE);
		response.setCharacterEncoding(StandardCharsets.UTF_8.name());
		response.getOutputStream().write(payload);
	}
}
