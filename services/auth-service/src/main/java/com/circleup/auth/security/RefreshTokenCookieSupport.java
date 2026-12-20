package com.circleup.auth.security;

import com.circleup.auth.config.RefreshTokenProperties;
import com.circleup.auth.exception.ForbiddenOriginException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.URISyntaxException;
import java.time.Duration;
import java.util.Locale;
import java.util.Optional;

/**
 * Helper for building HttpOnly refresh cookies, extracting cookie values, and enforcing
 * Origin/Referer CSRF checks on cookie-authenticated endpoints.
 */
@Component
public class RefreshTokenCookieSupport {

	private final RefreshTokenProperties properties;

	public RefreshTokenCookieSupport(RefreshTokenProperties properties) {
		this.properties = properties;
	}

	public ResponseCookie buildRefreshCookie(String rawToken, Duration maxAge) {
		return ResponseCookie.from(properties.getCookieName(), rawToken)
				.httpOnly(true)
				.secure(properties.isCookieSecure())
				.sameSite(properties.getCookieSameSite())
				.path(properties.getCookiePath())
				.maxAge(maxAge)
				.build();
	}

	public ResponseCookie buildClearCookie() {
		return ResponseCookie.from(properties.getCookieName(), "")
				.httpOnly(true)
				.secure(properties.isCookieSecure())
				.sameSite(properties.getCookieSameSite())
				.path(properties.getCookiePath())
				.maxAge(Duration.ZERO)
				.build();
	}

	public Optional<String> extractRefreshToken(HttpServletRequest request) {
		Cookie[] cookies = request.getCookies();
		if (cookies == null) {
			return Optional.empty();
		}
		String expectedName = properties.getCookieName();
		for (Cookie cookie : cookies) {
			if (expectedName.equals(cookie.getName()) && cookie.getValue() != null && !cookie.getValue().isBlank()) {
				return Optional.of(cookie.getValue());
			}
		}
		return Optional.empty();
	}

	/**
	 * Validates the Origin (or Referer origin) header against configured allowed origins.
	 * Rejects malformed headers always, and rejects missing Origin/Referer headers when
	 * requireOriginHeader is enabled (true in production).
	 */
	public void assertAllowedOrigin(HttpServletRequest request) {
		String rawOrigin = request.getHeader(HttpHeaders.ORIGIN);
		String rawReferer = request.getHeader(HttpHeaders.REFERER);

		String resolvedOrigin;
		if (rawOrigin != null && !rawOrigin.isBlank()) {
			resolvedOrigin = rawOrigin;
		} else if (rawReferer != null && !rawReferer.isBlank()) {
			resolvedOrigin = extractOriginFromReferer(rawReferer);
			if (resolvedOrigin == null) {
				throw new ForbiddenOriginException("Request origin is malformed.");
			}
		} else {
			if (properties.isRequireOriginHeader()) {
				throw new ForbiddenOriginException("Request origin header is required.");
			}
			return;
		}

		String normalized = normalizeOrigin(resolvedOrigin);
		boolean allowed = properties.getAllowedOrigins().stream()
				.map(RefreshTokenCookieSupport::normalizeOrigin)
				.anyMatch(normalized::equals);

		if (!allowed) {
			throw new ForbiddenOriginException("Request origin is not permitted.");
		}
	}

	private static String extractOriginFromReferer(String referer) {
		if (referer == null || referer.isBlank()) {
			return null;
		}
		try {
			URI uri = new URI(referer.trim());
			if (uri.getScheme() == null || uri.getHost() == null) {
				return null;
			}
			int port = uri.getPort();
			return port == -1
					? uri.getScheme() + "://" + uri.getHost()
					: uri.getScheme() + "://" + uri.getHost() + ":" + port;
		} catch (URISyntaxException ex) {
			return null;
		}
	}

	private static String normalizeOrigin(String origin) {
		String trimmed = origin.trim().toLowerCase(Locale.ROOT);
		while (trimmed.endsWith("/")) {
			trimmed = trimmed.substring(0, trimmed.length() - 1);
		}
		return trimmed;
	}
}
