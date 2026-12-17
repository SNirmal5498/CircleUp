package com.circleup.media.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Externalized MinIO object storage configuration properties.
 * Credentials are optional at startup so tests and non-storage endpoints can run without a live MinIO server,
 * while storage operations fail closed with MediaStorageUnavailableException if configuration is incomplete.
 */
@ConfigurationProperties(prefix = "circleup.minio")
public class MinioProperties {

	private String endpoint = "http://localhost:9000";
	private String publicEndpoint = "";
	private String accessKey = "";
	private String secretKey = "";
	private String bucket = "circleup-media";
	private String region = "us-east-1";
	private Duration presignedUrlExpiry = Duration.ofMinutes(15);
	private Duration downloadUrlExpiry = Duration.ofMinutes(15);

	public String getEndpoint() {
		return endpoint;
	}

	public void setEndpoint(String endpoint) {
		this.endpoint = endpoint;
	}

	public String getPublicEndpoint() {
		return publicEndpoint;
	}

	public void setPublicEndpoint(String publicEndpoint) {
		this.publicEndpoint = publicEndpoint;
	}

	public String getAccessKey() {
		return accessKey;
	}

	public void setAccessKey(String accessKey) {
		this.accessKey = accessKey;
	}

	public String getSecretKey() {
		return secretKey;
	}

	public void setSecretKey(String secretKey) {
		this.secretKey = secretKey;
	}

	public String getBucket() {
		return bucket;
	}

	public void setBucket(String bucket) {
		this.bucket = bucket;
	}

	public String getRegion() {
		return region;
	}

	public void setRegion(String region) {
		this.region = region;
	}

	public Duration getPresignedUrlExpiry() {
		return presignedUrlExpiry;
	}

	public void setPresignedUrlExpiry(Duration presignedUrlExpiry) {
		this.presignedUrlExpiry = presignedUrlExpiry;
	}

	public Duration getDownloadUrlExpiry() {
		return downloadUrlExpiry;
	}

	public void setDownloadUrlExpiry(Duration downloadUrlExpiry) {
		this.downloadUrlExpiry = downloadUrlExpiry;
	}

	/**
	 * Returns the browser-accessible endpoint, falling back to internal endpoint when publicEndpoint is blank.
	 */
	public String resolvePublicEndpoint() {
		if (publicEndpoint != null && !publicEndpoint.isBlank()) {
			return publicEndpoint.trim();
		}
		return endpoint != null ? endpoint.trim() : "";
	}

	/**
	 * Returns true only when endpoint, accessKey, secretKey, and bucket are all non-blank.
	 */
	public boolean isConfigured() {
		return isNotBlank(endpoint)
				&& isNotBlank(accessKey)
				&& isNotBlank(secretKey)
				&& isNotBlank(bucket);
	}

	private boolean isNotBlank(String value) {
		return value != null && !value.isBlank();
	}
}
