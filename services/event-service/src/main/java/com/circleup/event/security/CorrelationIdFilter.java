package com.circleup.event.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Propagates or generates a sanitized X-Request-Id
 * correlation identifier for logs and error responses.
 */
@Component
public class CorrelationIdFilter extends OncePerRequestFilter {

    public static final String CORRELATION_HEADER = "X-Request-Id";
    public static final String CORRELATION_ATTRIBUTE = "circleup.correlationId";
    public static final String MDC_KEY = "correlationId";

    private static final int MAX_CORRELATION_ID_LENGTH = 128;

    private static final Pattern SAFE_CORRELATION_ID =
            Pattern.compile("^[A-Za-z0-9._:/-]+$");

    public static String sanitize(String rawCorrelationId) {

        if (rawCorrelationId == null) {
            return null;
        }

        String trimmed = rawCorrelationId.trim();

        if (trimmed.isEmpty()
                || trimmed.length() > MAX_CORRELATION_ID_LENGTH) {
            return null;
        }

        return SAFE_CORRELATION_ID.matcher(trimmed).matches()
                ? trimmed : null;
    }

    public static String resolveFromRequest(HttpServletRequest request) {

        if (request == null) {
            return null;
        }

        Object attribute = request.getAttribute(CORRELATION_ATTRIBUTE);

        if (attribute instanceof String correlationId
                && !correlationId.isBlank()) {
            return correlationId;
        }

        return sanitize(request.getHeader(CORRELATION_HEADER));
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {

        String correlationId =
                sanitize(request.getHeader(CORRELATION_HEADER));

        if (correlationId == null) {
            correlationId = UUID.randomUUID().toString();
        }

        request.setAttribute(CORRELATION_ATTRIBUTE, correlationId);

        if (!response.containsHeader(CORRELATION_HEADER)) {
            response.setHeader(CORRELATION_HEADER, correlationId);
        }

        MDC.put(MDC_KEY, correlationId);

        try {
            filterChain.doFilter(request, response);
        } finally {
            MDC.remove(MDC_KEY);
        }
    }
}
