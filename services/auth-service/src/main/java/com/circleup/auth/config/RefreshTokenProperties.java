package com.circleup.auth.config;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;
import java.util.List;

/**
 * Externalized configuration properties for opaque rotating refresh tokens and HttpOnly cookies.
 */
@Validated
@ConfigurationProperties(prefix = "circleup.refresh-token")
public class RefreshTokenProperties {

	private boolean enabled = true;

	@NotBlank
	private String cookieName = "circleup_refresh_token";

	@NotBlank
	private String cookiePath = "/api/auth";

	@NotBlank
	private String cookieSameSite = "Lax";

	private boolean cookieSecure = true;

	private boolean requireOriginHeader = false;

	@NotNull
	private Duration expiration = Duration.ofDays(7);

	@NotBlank
	private String keyPrefix = "circleup:auth";

	private List<String> allowedOrigins = List.of(
			"http://localhost:5173",
			"http://localhost:5174",
			"http://localhost:8080"
	);

	public boolean isEnabled() {
		return enabled;
	}

	public void setEnabled(boolean enabled) {
		this.enabled = enabled;
	}

	public String getCookieName() {
		return cookieName;
	}

	public void setCookieName(String cookieName) {
		this.cookieName = cookieName;
	}

	public String getCookiePath() {
		return cookiePath;
	}

	public void setCookiePath(String cookiePath) {
		this.cookiePath = cookiePath;
	}

	public String getCookieSameSite() {
		return cookieSameSite;
	}

	public void setCookieSameSite(String cookieSameSite) {
		this.cookieSameSite = cookieSameSite;
	}

	public boolean isCookieSecure() {
		return cookieSecure;
	}

	public void setCookieSecure(boolean cookieSecure) {
		this.cookieSecure = cookieSecure;
	}

	public boolean isRequireOriginHeader() {
		return requireOriginHeader;
	}

	public void setRequireOriginHeader(boolean requireOriginHeader) {
		this.requireOriginHeader = requireOriginHeader;
	}

	public Duration getExpiration() {
		return expiration;
	}

	public void setExpiration(Duration expiration) {
		this.expiration = expiration;
	}

	public String getKeyPrefix() {
		return keyPrefix;
	}

	public void setKeyPrefix(String keyPrefix) {
		this.keyPrefix = keyPrefix;
	}

	public List<String> getAllowedOrigins() {
		return allowedOrigins;
	}

	public void setAllowedOrigins(List<String> allowedOrigins) {
		this.allowedOrigins = allowedOrigins == null ? List.of() : List.copyOf(allowedOrigins);
	}
}
