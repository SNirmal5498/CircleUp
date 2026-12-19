package com.circleup.auth.config;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

/**
 * Externalized configuration properties for email verification tokens and links.
 */
@Validated
@ConfigurationProperties(prefix = "circleup.email-verification")
public class EmailVerificationProperties {

	private boolean enabled = true;

	@NotNull
	private Duration tokenExpiration = Duration.ofHours(24);

	@NotBlank
	private String verificationBaseUrl = "http://localhost:5173/verify-email";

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

	public String getVerificationBaseUrl() {
		return verificationBaseUrl;
	}

	public void setVerificationBaseUrl(String verificationBaseUrl) {
		this.verificationBaseUrl = verificationBaseUrl;
	}
}
