package com.circleup.group_service.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.jspecify.annotations.NonNull;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

/**
 * Propagates X-Request-Id into MDC and response headers for correlation across CircleUp services.
 */
@Component
public class CorrelationIdFilter extends OncePerRequestFilter {

	public static final String CORRELATION_HEADER = "X-Request-Id";
	public static final String MDC_KEY = "correlationId";

	@Override
	protected void doFilterInternal(
			@NonNull HttpServletRequest request,
			@NonNull HttpServletResponse response,
			@NonNull FilterChain filterChain
	) throws ServletException, IOException {
		String correlationId = resolveFromRequest(request);
		if (correlationId == null || correlationId.isBlank()) {
			correlationId = UUID.randomUUID().toString();
		}
		MDC.put(MDC_KEY, correlationId);
		response.setHeader(CORRELATION_HEADER, correlationId);
		try {
			filterChain.doFilter(request, response);
		} finally {
			MDC.remove(MDC_KEY);
		}
	}

	public static String resolveFromRequest(HttpServletRequest request) {
		if (request == null) {
			return null;
		}
		String header = request.getHeader(CORRELATION_HEADER);
		if (header != null && !header.isBlank() && header.length() <= 128) {
			return header.trim();
		}
		String fromMdc = MDC.get(MDC_KEY);
		return (fromMdc != null && !fromMdc.isBlank()) ? fromMdc : null;
	}
}
