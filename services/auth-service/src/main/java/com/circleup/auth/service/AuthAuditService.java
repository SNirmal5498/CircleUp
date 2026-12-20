package com.circleup.auth.service;

import com.circleup.auth.model.AuthAuditEventType;
import com.circleup.auth.model.AuthAuditLog;
import com.circleup.auth.model.AuthAuditOutcome;
import com.circleup.auth.repository.AuthAuditLogRepository;
import com.circleup.auth.security.ClientIpResolver;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Persists sanitized security audit events independently of caller transactions.
 * Failures during audit persistence are logged safely and never break authentication flows.
 */
@Service
public class AuthAuditService {

	private static final int MAX_CORRELATION_ID_LENGTH = 128;
	private static final int MAX_SOURCE_IP_LENGTH = 64;
	private static final int MAX_USER_AGENT_LENGTH = 255;
	private static final int MAX_METADATA_LENGTH = 1024;
	private static final int MAX_METADATA_VALUE_LENGTH = 128;
	private static final String MDC_CORRELATION_ID = "correlationId";
	private static final String HEADER_REQUEST_ID = "X-Request-Id";

	private static final List<String> FORBIDDEN_KEY_FRAGMENTS = List.of(
			"password", "token", "secret", "cookie", "jwt", "authorization", "hash", "credential"
	);

	private static final Logger log = LoggerFactory.getLogger(AuthAuditService.class);

	private final AuthAuditLogRepository auditLogRepository;
	private final ClientIpResolver clientIpResolver;

	public AuthAuditService(AuthAuditLogRepository auditLogRepository, ClientIpResolver clientIpResolver) {
		this.auditLogRepository = auditLogRepository;
		this.clientIpResolver = clientIpResolver;
	}

	/**
	 * Records a security audit event in its own transaction so failure/security events persist
	 * even if the primary authentication transaction rolls back.
	 */
	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public void record(
			AuthAuditEventType eventType,
			AuthAuditOutcome outcome,
			UUID userId,
			HttpServletRequest request,
			Map<String, String> rawMetadata
	) {
		try {
			String correlationId = resolveCorrelationId(request);
			String sourceIp = request != null ? sanitize(clientIpResolver.resolve(request), MAX_SOURCE_IP_LENGTH) : null;
			String userAgent = request != null
					? sanitize(request.getHeader(HttpHeaders.USER_AGENT), MAX_USER_AGENT_LENGTH)
					: null;
			String metadata = sanitizeMetadata(rawMetadata);

			AuthAuditLog entry = new AuthAuditLog(
					userId,
					eventType,
					outcome,
					Instant.now(),
					correlationId,
					sourceIp,
					userAgent,
					metadata
			);
			auditLogRepository.saveAndFlush(entry);
		} catch (RuntimeException ex) {
			log.error("Failed to persist auth audit event type={} ({})",
					eventType, ex.getClass().getSimpleName());
		}
	}

	public void record(
			AuthAuditEventType eventType,
			AuthAuditOutcome outcome,
			UUID userId,
			HttpServletRequest request
	) {
		record(eventType, outcome, userId, request, Map.of());
	}

	private String resolveCorrelationId(HttpServletRequest request) {
		String fromMdc = MDC.get(MDC_CORRELATION_ID);
		if (fromMdc != null && !fromMdc.isBlank()) {
			return sanitize(fromMdc, MAX_CORRELATION_ID_LENGTH);
		}
		if (request != null) {
			String fromHeader = request.getHeader(HEADER_REQUEST_ID);
			if (fromHeader != null && !fromHeader.isBlank()) {
				return sanitize(fromHeader, MAX_CORRELATION_ID_LENGTH);
			}
		}
		return null;
	}

	static String sanitize(String value, int maxLength) {
		if (value == null || value.isBlank()) {
			return null;
		}
		StringBuilder cleaned = new StringBuilder(Math.min(value.length(), maxLength));
		for (int i = 0; i < value.length() && cleaned.length() < maxLength; i++) {
			char ch = value.charAt(i);
			if (ch >= 0x20 && ch != 0x7F) {
				cleaned.append(ch);
			} else {
				cleaned.append(' ');
			}
		}
		String result = cleaned.toString().trim();
		return result.isEmpty() ? null : result;
	}

	static String sanitizeMetadata(Map<String, String> rawMetadata) {
		if (rawMetadata == null || rawMetadata.isEmpty()) {
			return null;
		}
		String encoded = rawMetadata.entrySet().stream()
				.filter(entry -> entry.getKey() != null && !entry.getKey().isBlank())
				.filter(entry -> !isSensitiveKey(entry.getKey()))
				.map(entry -> {
					String key = sanitize(entry.getKey(), 64);
					String val = sanitize(entry.getValue(), MAX_METADATA_VALUE_LENGTH);
					return (key == null || val == null) ? null : key + "=" + val;
				})
				.filter(pair -> pair != null)
				.collect(Collectors.joining(";"));

		if (encoded.isEmpty()) {
			return null;
		}
		return encoded.length() > MAX_METADATA_LENGTH
				? encoded.substring(0, MAX_METADATA_LENGTH)
				: encoded;
	}

	private static boolean isSensitiveKey(String key) {
		String lower = key.toLowerCase(Locale.ROOT);
		for (String fragment : FORBIDDEN_KEY_FRAGMENTS) {
			if (lower.contains(fragment)) {
				return true;
			}
		}
		return false;
	}
}
