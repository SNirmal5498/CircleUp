package com.circleup.auth.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Externalized configuration for the transactional email outbox worker and payload encryption.
 */
@ConfigurationProperties(prefix = "circleup.email-outbox")
public class EmailOutboxProperties {

	private boolean workerEnabled = true;
	private long pollIntervalMs = 5000L;
	private int batchSize = 20;
	private int maxAttempts = 5;
	private Duration initialBackoff = Duration.ofSeconds(30);
	private Duration maxBackoff = Duration.ofHours(1);
	private Duration lockLease = Duration.ofMinutes(2);
	private String encryptionKey = "";
	private boolean retentionEnabled = true;
	private Duration sentRetention = Duration.ofDays(30);
	private Duration deadLetterRetention = Duration.ofDays(90);
	private long cleanupIntervalMs = 3_600_000L;

	public boolean isWorkerEnabled() {
		return workerEnabled;
	}

	public void setWorkerEnabled(boolean workerEnabled) {
		this.workerEnabled = workerEnabled;
	}

	public long getPollIntervalMs() {
		return pollIntervalMs;
	}

	public void setPollIntervalMs(long pollIntervalMs) {
		this.pollIntervalMs = pollIntervalMs;
	}

	public int getBatchSize() {
		return batchSize;
	}

	public void setBatchSize(int batchSize) {
		this.batchSize = batchSize;
	}

	public int getMaxAttempts() {
		return maxAttempts;
	}

	public void setMaxAttempts(int maxAttempts) {
		this.maxAttempts = maxAttempts;
	}

	public Duration getInitialBackoff() {
		return initialBackoff;
	}

	public void setInitialBackoff(Duration initialBackoff) {
		this.initialBackoff = initialBackoff;
	}

	public Duration getMaxBackoff() {
		return maxBackoff;
	}

	public void setMaxBackoff(Duration maxBackoff) {
		this.maxBackoff = maxBackoff;
	}

	public Duration getLockLease() {
		return lockLease;
	}

	public void setLockLease(Duration lockLease) {
		this.lockLease = lockLease;
	}

	public String getEncryptionKey() {
		return encryptionKey;
	}

	public void setEncryptionKey(String encryptionKey) {
		this.encryptionKey = encryptionKey;
	}

	public boolean isRetentionEnabled() {
		return retentionEnabled;
	}

	public void setRetentionEnabled(boolean retentionEnabled) {
		this.retentionEnabled = retentionEnabled;
	}

	public Duration getSentRetention() {
		return sentRetention;
	}

	public void setSentRetention(Duration sentRetention) {
		this.sentRetention = sentRetention;
	}

	public Duration getDeadLetterRetention() {
		return deadLetterRetention;
	}

	public void setDeadLetterRetention(Duration deadLetterRetention) {
		this.deadLetterRetention = deadLetterRetention;
	}

	public long getCleanupIntervalMs() {
		return cleanupIntervalMs;
	}

	public void setCleanupIntervalMs(long cleanupIntervalMs) {
		this.cleanupIntervalMs = cleanupIntervalMs;
	}
}
