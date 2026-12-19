package com.circleup.auth.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuration for optional best-effort profile initialization in User Service after registration.
 */
@ConfigurationProperties(prefix = "circleup.user-service")
public class UserProfileSyncProperties {

	private boolean syncEnabled = false;
	private String baseUrl = "http://localhost:8081";
	private int timeoutMs = 3000;

	public boolean isSyncEnabled() {
		return syncEnabled;
	}

	public void setSyncEnabled(boolean syncEnabled) {
		this.syncEnabled = syncEnabled;
	}

	public String getBaseUrl() {
		return baseUrl;
	}

	public void setBaseUrl(String baseUrl) {
		this.baseUrl = baseUrl;
	}

	public int getTimeoutMs() {
		return timeoutMs;
	}

	public void setTimeoutMs(int timeoutMs) {
		this.timeoutMs = timeoutMs;
	}
}
