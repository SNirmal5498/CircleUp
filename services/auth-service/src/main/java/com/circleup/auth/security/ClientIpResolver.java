package com.circleup.auth.security;

import com.circleup.auth.config.RateLimitProperties;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Component;

/**
 * Resolves the caller IP address safely without trusting spoofable forwarding headers unless configured.
 */
@Component
public class ClientIpResolver {

	private static final String X_FORWARDED_FOR = "X-Forwarded-For";
	private static final String X_REAL_IP = "X-Real-IP";

	private final RateLimitProperties properties;

	public ClientIpResolver(RateLimitProperties properties) {
		this.properties = properties;
	}

	public String resolve(HttpServletRequest request) {
		if (request == null) {
			return "unknown";
		}

		if (properties.isTrustForwardedHeaders()) {
			String forwardedFor = request.getHeader(X_FORWARDED_FOR);
			if (forwardedFor != null && !forwardedFor.isBlank()) {
				int commaIndex = forwardedFor.indexOf(',');
				String firstHop = (commaIndex >= 0 ? forwardedFor.substring(0, commaIndex) : forwardedFor).trim();
				if (!firstHop.isEmpty() && firstHop.length() <= 64) {
					return firstHop;
				}
			}
			String realIp = request.getHeader(X_REAL_IP);
			if (realIp != null && !realIp.isBlank() && realIp.trim().length() <= 64) {
				return realIp.trim();
			}
		}

		String remoteAddr = request.getRemoteAddr();
		return remoteAddr != null && !remoteAddr.isBlank() ? remoteAddr.trim() : "unknown";
	}
}
