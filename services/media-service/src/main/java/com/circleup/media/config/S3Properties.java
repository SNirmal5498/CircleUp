package com.circleup.media.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Configuration properties for Amazon S3 object storage (AWS SDK v2).
 * Credentials are never configured here; production uses IAM roles via DefaultCredentialsProvider.
 */
@Component
@ConfigurationProperties(prefix = "circleup.s3")
public class S3Properties {

	private String bucket = "";
	private String region = "us-east-1";
	private Duration presignedUrlExpiry = Duration.ofMinutes(15);
	private Duration downloadUrlExpiry = Duration.ofMinutes(15);
	private String endpoint = "";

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

	public String getEndpoint() {
		return endpoint;
	}

	public void setEndpoint(String endpoint) {
		this.endpoint = endpoint;
	}

	public boolean isConfigured() {
		return bucket != null && !bucket.isBlank()
				&& region != null && !region.isBlank();
	}
}
