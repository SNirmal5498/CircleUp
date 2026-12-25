package com.circleup.call.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Configuration properties for REST fallback calls to Group Service.
 */
@ConfigurationProperties(prefix = "circleup.group-service")
public class GroupServiceProperties {

	private String baseUrl = "http://circleup-group:8083";
	private Duration connectTimeout = Duration.ofSeconds(2);
	private Duration readTimeout = Duration.ofSeconds(3);

	public String getBaseUrl() {
		return baseUrl;
	}

	public void setBaseUrl(String baseUrl) {
		this.baseUrl = baseUrl;
	}

	public Duration getConnectTimeout() {
		return connectTimeout;
	}

	public void setConnectTimeout(Duration connectTimeout) {
		this.connectTimeout = connectTimeout;
	}

	public Duration getReadTimeout() {
		return readTimeout;
	}

	public void setReadTimeout(Duration readTimeout) {
		this.readTimeout = readTimeout;
	}

	public void validate() {
		if (baseUrl == null || baseUrl.isBlank()) {
			throw new IllegalStateException("GROUP_SERVICE_URL must not be blank.");
		}
		if (connectTimeout == null || connectTimeout.isZero() || connectTimeout.isNegative()) {
			throw new IllegalStateException("Group Service connect timeout must be positive.");
		}
		if (readTimeout == null || readTimeout.isZero() || readTimeout.isNegative()) {
			throw new IllegalStateException("Group Service read timeout must be positive.");
		}
	}
}
