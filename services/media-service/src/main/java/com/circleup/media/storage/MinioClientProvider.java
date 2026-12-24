package com.circleup.media.storage;

import com.circleup.media.config.MinioProperties;
import io.minio.MinioClient;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Lazily builds internal and public MinioClient instances from MinioProperties.
 */
@Component
@ConditionalOnProperty(name = "circleup.storage.provider", havingValue = "minio", matchIfMissing = true)
public class MinioClientProvider {

	private final MinioProperties minioProperties;
	private volatile MinioClient internalClient;
	private volatile MinioClient publicClient;

	public MinioClientProvider(MinioProperties minioProperties) {
		this.minioProperties = minioProperties;
	}

	public MinioClient getInternalClient() {
		ensureConfigured();
		if (internalClient == null) {
			synchronized (this) {
				if (internalClient == null) {
					internalClient = buildClient(minioProperties.getEndpoint().trim());
				}
			}
		}
		return internalClient;
	}

	public MinioClient getPublicClient() {
		ensureConfigured();
		if (publicClient == null) {
			synchronized (this) {
				if (publicClient == null) {
					publicClient = buildClient(minioProperties.resolvePublicEndpoint());
				}
			}
		}
		return publicClient;
	}

	private void ensureConfigured() {
		if (!minioProperties.isConfigured()) {
			throw new MediaStorageUnavailableException("MinIO object storage is not configured.");
		}
	}

	private MinioClient buildClient(String endpoint) {
		MinioClient.Builder builder = MinioClient.builder()
				.endpoint(endpoint)
				.credentials(minioProperties.getAccessKey(), minioProperties.getSecretKey());
		if (minioProperties.getRegion() != null && !minioProperties.getRegion().isBlank()) {
			builder.region(minioProperties.getRegion().trim());
		}
		return builder.build();
	}
}
