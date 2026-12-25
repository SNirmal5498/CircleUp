package com.circleup.media.storage;

import com.circleup.media.config.MinioProperties;
import io.minio.GetObjectArgs;
import io.minio.GetPresignedObjectUrlArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.RemoveObjectArgs;
import io.minio.StatObjectArgs;
import io.minio.StatObjectResponse;
import io.minio.errors.ErrorResponseException;
import io.minio.http.Method;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

/**
 * MinIO-backed MediaStorageClient.
 * Uses the public endpoint for browser presigned PUT URLs and the internal endpoint for backend stat/delete calls.
 */
@Component
@ConditionalOnProperty(name = "circleup.storage.provider", havingValue = "minio", matchIfMissing = true)
public class MinioMediaStorageClient implements MediaStorageClient {

	private static final String ERROR_CODE_NO_SUCH_KEY = "NoSuchKey";
	private static final String ERROR_CODE_NO_SUCH_OBJECT = "NoSuchObject";

	private final MinioProperties minioProperties;
	private final MinioClientProvider clientProvider;

	public MinioMediaStorageClient(MinioProperties minioProperties, MinioClientProvider clientProvider) {
		this.minioProperties = minioProperties;
		this.clientProvider = clientProvider;
	}

	@Override
	public PresignedUploadUrl generatePresignedPutUrl(String objectKey, String contentType, Duration expiry) {
		validateObjectKey(objectKey);
		ensureConfigured();

		Duration effectiveExpiry = (expiry != null && !expiry.isZero() && !expiry.isNegative())
				? expiry
				: minioProperties.getPresignedUrlExpiry();
		int expirySeconds = Math.toIntExact(Math.max(1L, effectiveExpiry.toSeconds()));

		try {
			MinioClient publicClient = clientProvider.getPublicClient();
			GetPresignedObjectUrlArgs.Builder args = GetPresignedObjectUrlArgs.builder()
					.method(Method.PUT)
					.bucket(minioProperties.getBucket())
					.object(objectKey)
					.expiry(expirySeconds, TimeUnit.SECONDS);

			if (contentType != null && !contentType.isBlank()) {
				args.extraHeaders(Map.of("Content-Type", contentType));
			}

			String url = publicClient.getPresignedObjectUrl(args.build());
			Instant expiresAt = Instant.now().plusSeconds(expirySeconds);
			return new PresignedUploadUrl(url, minioProperties.getBucket(), objectKey, expiresAt);
		} catch (MediaStorageUnavailableException ex) {
			throw ex;
		} catch (Exception ex) {
			throw new MediaStorageUnavailableException("Failed to generate presigned upload URL.", ex);
		}
	}

	@Override
	public PresignedDownloadUrl generatePresignedGetUrl(String objectKey, Duration expiry) {
		validateObjectKey(objectKey);
		ensureConfigured();

		Duration effectiveExpiry = (expiry != null && !expiry.isZero() && !expiry.isNegative())
				? expiry
				: minioProperties.getDownloadUrlExpiry();
		int expirySeconds = Math.toIntExact(Math.max(1L, effectiveExpiry.toSeconds()));

		try {
			MinioClient publicClient = clientProvider.getPublicClient();
			String url = publicClient.getPresignedObjectUrl(
					GetPresignedObjectUrlArgs.builder()
							.method(Method.GET)
							.bucket(minioProperties.getBucket())
							.object(objectKey)
							.expiry(expirySeconds, TimeUnit.SECONDS)
							.build()
			);
			Instant expiresAt = Instant.now().plusSeconds(expirySeconds);
			return new PresignedDownloadUrl(url, expiresAt);
		} catch (MediaStorageUnavailableException ex) {
			throw ex;
		} catch (Exception ex) {
			throw new MediaStorageUnavailableException("Failed to generate presigned download URL.", ex);
		}
	}

	@Override
	public boolean objectExists(String objectKey) {
		return getObjectMetadata(objectKey).isPresent();
	}

	@Override
	public Optional<StoredObjectMetadata> getObjectMetadata(String objectKey) {
		validateObjectKey(objectKey);
		ensureConfigured();

		try {
			MinioClient internalClient = clientProvider.getInternalClient();
			StatObjectResponse stat = internalClient.statObject(
					StatObjectArgs.builder()
							.bucket(minioProperties.getBucket())
							.object(objectKey)
							.build()
			);
			return Optional.of(new StoredObjectMetadata(
					minioProperties.getBucket(),
					objectKey,
					stat.size(),
					stat.contentType()
			));
		} catch (ErrorResponseException ex) {
			if (isNotFoundError(ex)) {
				return Optional.empty();
			}
			throw new MediaStorageUnavailableException("Failed to read object metadata from MinIO.", ex);
		} catch (MediaStorageUnavailableException ex) {
			throw ex;
		} catch (Exception ex) {
			throw new MediaStorageUnavailableException("MinIO object storage is unavailable.", ex);
		}
	}

	@Override
	public void deleteObject(String objectKey) {
		validateObjectKey(objectKey);
		ensureConfigured();

		try {
			MinioClient internalClient = clientProvider.getInternalClient();
			internalClient.removeObject(
					RemoveObjectArgs.builder()
							.bucket(minioProperties.getBucket())
							.object(objectKey)
							.build()
			);
		} catch (ErrorResponseException ex) {
			if (isNotFoundError(ex)) {
				return;
			}
			throw new MediaStorageUnavailableException("Failed to delete object from MinIO.", ex);
		} catch (MediaStorageUnavailableException ex) {
			throw ex;
		} catch (Exception ex) {
			throw new MediaStorageUnavailableException("Failed to delete object from MinIO.", ex);
		}
	}

	@Override
	public void putObject(String objectKey, byte[] data, String contentType) {
		validateObjectKey(objectKey);
		Objects.requireNonNull(data, "data must not be null");
		ensureConfigured();

		try (ByteArrayInputStream stream = new ByteArrayInputStream(data)) {
			MinioClient internalClient = clientProvider.getInternalClient();
			internalClient.putObject(
					PutObjectArgs.builder()
							.bucket(minioProperties.getBucket())
							.object(objectKey)
							.stream(stream, data.length, -1)
							.contentType(contentType != null && !contentType.isBlank()
									? contentType
									: "application/octet-stream")
							.build()
			);
		} catch (MediaStorageUnavailableException ex) {
			throw ex;
		} catch (Exception ex) {
			throw new MediaStorageUnavailableException("Failed to upload object to MinIO.", ex);
		}
	}

	@Override
	public Optional<byte[]> getObjectBytes(String objectKey) {
		validateObjectKey(objectKey);
		ensureConfigured();

		try (InputStream stream = clientProvider.getInternalClient().getObject(
				GetObjectArgs.builder()
						.bucket(minioProperties.getBucket())
						.object(objectKey)
						.build()
		)) {
			return Optional.of(stream.readAllBytes());
		} catch (ErrorResponseException ex) {
			if (isNotFoundError(ex)) {
				return Optional.empty();
			}
			throw new MediaStorageUnavailableException("Failed to read object from MinIO.", ex);
		} catch (MediaStorageUnavailableException ex) {
			throw ex;
		} catch (Exception ex) {
			throw new MediaStorageUnavailableException("MinIO object storage is unavailable.", ex);
		}
	}

	private void ensureConfigured() {
		if (!minioProperties.isConfigured()) {
			throw new MediaStorageUnavailableException("MinIO object storage is not configured.");
		}
	}

	private void validateObjectKey(String objectKey) {
		Objects.requireNonNull(objectKey, "objectKey must not be null");
		if (objectKey.isBlank()) {
			throw new IllegalArgumentException("objectKey must not be blank");
		}
	}

	private boolean isNotFoundError(ErrorResponseException ex) {
		String code = ex.errorResponse() != null ? ex.errorResponse().code() : null;
		if (code != null && !code.isBlank()) {
			return ERROR_CODE_NO_SUCH_KEY.equals(code) || ERROR_CODE_NO_SUCH_OBJECT.equals(code);
		}
		int httpCode = ex.response() != null ? ex.response().code() : 0;
		return httpCode == 404;
	}
}
