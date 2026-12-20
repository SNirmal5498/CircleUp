package com.circleup.media.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Configuration properties for scheduled abandoned-upload cleanup.
 */
@ConfigurationProperties(prefix = "circleup.media.cleanup")
public class MediaUploadCleanupProperties {

	private boolean enabled = true;
	private Duration pendingExpiration = Duration.ofMinutes(30);
	private Duration failedRetention = Duration.ofMinutes(30);
	private Duration cleanupInterval = Duration.ofMinutes(15);
	private int batchSize = 50;

	public boolean isEnabled() {
		return enabled;
	}

	public void setEnabled(boolean enabled) {
		this.enabled = enabled;
	}

	public Duration getPendingExpiration() {
		return pendingExpiration;
	}

	public void setPendingExpiration(Duration pendingExpiration) {
		this.pendingExpiration = pendingExpiration;
	}

	public Duration getFailedRetention() {
		return failedRetention;
	}

	public void setFailedRetention(Duration failedRetention) {
		this.failedRetention = failedRetention;
	}

	public Duration getCleanupInterval() {
		return cleanupInterval;
	}

	public void setCleanupInterval(Duration cleanupInterval) {
		this.cleanupInterval = cleanupInterval;
	}

	public int getBatchSize() {
		return batchSize;
	}

	public void setBatchSize(int batchSize) {
		this.batchSize = batchSize;
	}
}
