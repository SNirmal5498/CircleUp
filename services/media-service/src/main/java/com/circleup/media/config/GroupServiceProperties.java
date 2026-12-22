package com.circleup.media.config;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

/**
 * Configuration properties for internal HTTP calls to CircleUp Group Service.
 */
@Validated
@ConfigurationProperties(prefix = "circleup.group-service")
public class GroupServiceProperties {

	@NotBlank(message = "Group Service base URL (GROUP_SERVICE_URL) must not be blank")
	private String baseUrl = "http://circleup-group:8083";

	@NotNull(message = "Group Service connect timeout must not be null")
	private Duration connectTimeout = Duration.ofSeconds(2);

	@NotNull(message = "Group Service read timeout must not be null")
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
			throw new IllegalStateException("Group Service base URL (GROUP_SERVICE_URL) must not be blank.");
		}
		if (connectTimeout == null || connectTimeout.isZero() || connectTimeout.isNegative()) {
			throw new IllegalStateException("Group Service connect timeout must be positive.");
		}
		if (readTimeout == null || readTimeout.isZero() || readTimeout.isNegative()) {
			throw new IllegalStateException("Group Service read timeout must be positive.");
		}
	}
}
