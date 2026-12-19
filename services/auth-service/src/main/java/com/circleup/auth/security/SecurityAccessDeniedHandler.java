package com.circleup.auth.security;

import com.circleup.auth.exception.ApiErrorResponseFactory;
import com.circleup.auth.model.AuthAuditEventType;
import com.circleup.auth.model.AuthAuditOutcome;
import com.circleup.auth.service.AuthAuditService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.Map;
import java.util.UUID;

/**
 * Emits ADR 0001 JSON 403 responses when an authenticated caller lacks required authority.
 * Records ADMIN_ACTION_DENIED audit events for denied requests under /api/admin/**.
 */
@Component
public class SecurityAccessDeniedHandler implements AccessDeniedHandler {

	private final ApiErrorResponseFactory errorResponseFactory;
	private final AuthAuditService auditService;

	public SecurityAccessDeniedHandler(ApiErrorResponseFactory errorResponseFactory) {
		this(errorResponseFactory, null);
	}

	@Autowired
	public SecurityAccessDeniedHandler(
			ApiErrorResponseFactory errorResponseFactory,
			AuthAuditService auditService
	) {
		this.errorResponseFactory = errorResponseFactory;
		this.auditService = auditService;
	}

	@Override
	public void handle(
			HttpServletRequest request,
			HttpServletResponse response,
			AccessDeniedException accessDeniedException
	) throws IOException {
		if (auditService != null && isAdminRequest(request)) {
			auditService.record(
					AuthAuditEventType.ADMIN_ACTION_DENIED,
					AuthAuditOutcome.FAILURE,
					resolveAuthenticatedUserId(),
					request,
					Map.of(
							"method", request.getMethod() != null ? request.getMethod() : "",
							"path", request.getRequestURI() != null ? request.getRequestURI() : ""
					)
			);
		}
		errorResponseFactory.writeServletResponse(
				response,
				request,
				HttpStatus.FORBIDDEN,
				"FORBIDDEN",
				"You do not have permission to access this resource."
		);
	}

	private static boolean isAdminRequest(HttpServletRequest request) {
		String uri = request != null ? request.getRequestURI() : null;
		return uri != null && uri.startsWith("/api/admin");
	}

	private static UUID resolveAuthenticatedUserId() {
		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		if (authentication == null || authentication.getPrincipal() == null) {
			return null;
		}
		try {
			return UUID.fromString(authentication.getPrincipal().toString());
		} catch (IllegalArgumentException ex) {
			return null;
		}
	}
}
