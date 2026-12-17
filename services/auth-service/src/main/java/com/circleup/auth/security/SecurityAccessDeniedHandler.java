package com.circleup.auth.security;

import com.circleup.auth.exception.ApiErrorResponseFactory;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * Emits ADR 0001 JSON 403 responses when an authenticated caller lacks required authority.
 */
@Component
public class SecurityAccessDeniedHandler implements AccessDeniedHandler {

	private final ApiErrorResponseFactory errorResponseFactory;

	public SecurityAccessDeniedHandler(ApiErrorResponseFactory errorResponseFactory) {
		this.errorResponseFactory = errorResponseFactory;
	}

	@Override
	public void handle(
			HttpServletRequest request,
			HttpServletResponse response,
			AccessDeniedException accessDeniedException
	) throws IOException {
		errorResponseFactory.writeServletResponse(
				response,
				request,
				HttpStatus.FORBIDDEN,
				"FORBIDDEN",
				"You do not have permission to access this resource."
		);
	}
}
