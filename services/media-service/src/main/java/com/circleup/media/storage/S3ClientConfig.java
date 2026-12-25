package com.circleup.media.storage;

import com.circleup.media.config.S3Properties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3ClientBuilder;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

import java.net.URI;
import java.time.Duration;

/**
 * Configures AWS SDK v2 S3Client and S3Presigner beans exclusively when
 * {@code circleup.storage.provider=s3}. Uses DefaultCredentialsProvider so
 * production workloads authenticate via IAM roles without hardcoded secrets.
 */
@Configuration
@ConditionalOnProperty(name = "circleup.storage.provider", havingValue = "s3")
public class S3ClientConfig {

	private final S3Properties s3Properties;

	public S3ClientConfig(S3Properties s3Properties) {
		this.s3Properties = s3Properties;
		validate(s3Properties);
	}

	@Bean(destroyMethod = "close")
	public S3Client s3Client() {
		Region region = Region.of(s3Properties.getRegion().trim());
		S3ClientBuilder builder = S3Client.builder()
				.region(region)
				.credentialsProvider(DefaultCredentialsProvider.create());

		URI endpointOverride = parseEndpointOverride(s3Properties.getEndpoint());
		if (endpointOverride != null) {
			builder.endpointOverride(endpointOverride)
					.serviceConfiguration(buildServiceConfiguration(s3Properties));
		}
		return builder.build();
	}

	@Bean(destroyMethod = "close")
	public S3Presigner s3Presigner() {
		Region region = Region.of(s3Properties.getRegion().trim());
		S3Presigner.Builder builder = S3Presigner.builder()
				.region(region)
				.credentialsProvider(DefaultCredentialsProvider.create());

		URI endpointOverride = parseEndpointOverride(s3Properties.getEndpoint());
		if (endpointOverride != null) {
			builder.endpointOverride(endpointOverride)
					.serviceConfiguration(buildServiceConfiguration(s3Properties));
		}
		return builder.build();
	}

	static S3Configuration buildServiceConfiguration(S3Properties props) {
		boolean customEndpoint = parseEndpointOverride(props.getEndpoint()) != null;
		return S3Configuration.builder()
				.pathStyleAccessEnabled(customEndpoint)
				.build();
	}

	static void validate(S3Properties props) {
		if (props == null) {
			throw new IllegalStateException("S3Properties must not be null when circleup.storage.provider=s3.");
		}
		if (props.getBucket() == null || props.getBucket().isBlank()) {
			throw new IllegalStateException("S3 bucket (S3_BUCKET) must be configured when circleup.storage.provider=s3.");
		}
		if (props.getRegion() == null || props.getRegion().isBlank()) {
			throw new IllegalStateException("AWS region (AWS_REGION) must be configured when circleup.storage.provider=s3.");
		}
		validatePositiveDuration(props.getPresignedUrlExpiry(), "circleup.s3.presigned-url-expiry");
		validatePositiveDuration(props.getDownloadUrlExpiry(), "circleup.s3.download-url-expiry");
		parseEndpointOverride(props.getEndpoint());
	}

	private static void validatePositiveDuration(Duration duration, String propertyName) {
		if (duration == null || duration.isZero() || duration.isNegative()) {
			throw new IllegalStateException(propertyName + " must be a positive duration.");
		}
	}

	private static URI parseEndpointOverride(String rawEndpoint) {
		if (rawEndpoint == null || rawEndpoint.isBlank()) {
			return null;
		}
		URI uri = URI.create(rawEndpoint.trim());
		if (uri.getScheme() == null || uri.getHost() == null) {
			throw new IllegalStateException("circleup.s3.endpoint must be a valid absolute URL with scheme and host.");
		}
		return uri;
	}
}
