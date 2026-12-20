package com.circleup.auth.config;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

/**
 * Externalized configuration properties for password reset tokens and recovery links.
 */
@Validated
@ConfigurationProperties(prefix = "circleup.password-reset")
public class PasswordResetProperties {

	private boolean enabled = true;

	@NotNull
	private Duration tokenExpiration = Duration.ofMinutes(30);

	@NotBlank
	private String resetBaseUrl = "http://localhost:5173/reset-password";

	public boolean isEnabled() {
		return enabled;
	}

	public void setEnabled(boolean enabled) {
		this.enabled = enabled;
	}

	public Duration getTokenExpiration() {
		return tokenExpiration;
	}

	public void setTokenExpiration(Duration tokenExpiration) {
		this.tokenExpiration = tokenExpiration;
	}

	public String getResetBaseUrl() {
		return resetBaseUrl;
	}

	public void setResetBaseUrl(String resetBaseUrl) {
		this.resetBaseUrl = resetBaseUrl;
	}
}
