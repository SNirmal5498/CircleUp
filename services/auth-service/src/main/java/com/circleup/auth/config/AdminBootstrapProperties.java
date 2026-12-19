package com.circleup.auth.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Externalized configuration for opt-in initial ROLE_ADMIN bootstrap provisioning.
 * Disabled by default; credentials must be supplied via environment variables only.
 */
@ConfigurationProperties(prefix = "circleup.admin-bootstrap")
public class AdminBootstrapProperties {

	private boolean enabled = false;
	private String email = "";
	private String password = "";

	public boolean isEnabled() {
		return enabled;
	}

	public void setEnabled(boolean enabled) {
		this.enabled = enabled;
	}

	public String getEmail() {
		return email;
	}

	public void setEmail(String email) {
		this.email = email;
	}

	public String getPassword() {
		return password;
	}

	public void setPassword(String password) {
		this.password = password;
	}
}
