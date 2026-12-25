package com.circleup.media.storage;

import com.circleup.media.config.S3Properties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.core.ResponseBytes;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.PresignedGetObjectRequest;
import software.amazon.awssdk.services.s3.presigner.model.PresignedPutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/**
 * AWS SDK v2 Amazon S3 implementation of {@link MediaStorageClient}.
 * Active exclusively when {@code circleup.storage.provider=s3}.
 */
@Component
@ConditionalOnProperty(name = "circleup.storage.provider", havingValue = "s3")
public class S3MediaStorageClient implements MediaStorageClient {

	private final S3Client s3Client;
	private final S3Presigner s3Presigner;
	private final S3Properties s3Properties;

	public S3MediaStorageClient(
			S3Client s3Client,
			S3Presigner s3Presigner,
			S3Properties s3Properties
	) {
		this.s3Client = Objects.requireNonNull(s3Client, "s3Client must not be null");
		this.s3Presigner = Objects.requireNonNull(s3Presigner, "s3Presigner must not be null");
		this.s3Properties = Objects.requireNonNull(s3Properties, "s3Properties must not be null");
	}

	@Override
	public PresignedUploadUrl generatePresignedPutUrl(String objectKey, String contentType, Duration expiry) {
		validateObjectKey(objectKey);
		ensureConfigured();

		Duration effectiveExpiry = resolveExpiry(expiry, s3Properties.getPresignedUrlExpiry());
		String bucket = s3Properties.getBucket().trim();

		try {
			PutObjectRequest.Builder objectRequestBuilder = PutObjectRequest.builder()
					.bucket(bucket)
					.key(objectKey);
			if (contentType != null && !contentType.isBlank()) {
				objectRequestBuilder.contentType(contentType);
			}

			PutObjectPresignRequest presignRequest = PutObjectPresignRequest.builder()
					.signatureDuration(effectiveExpiry)
					.putObjectRequest(objectRequestBuilder.build())
					.build();

			PresignedPutObjectRequest presigned = s3Presigner.presignPutObject(presignRequest);
			Instant expiresAt = presigned.expiration() != null
					? presigned.expiration()
					: Instant.now().plus(effectiveExpiry);
			return new PresignedUploadUrl(presigned.url().toString(), bucket, objectKey, expiresAt);
		} catch (SdkException ex) {
			throw new MediaStorageUnavailableException("Failed to generate presigned upload URL.", ex);
		}
	}

	@Override
	public PresignedDownloadUrl generatePresignedGetUrl(String objectKey, Duration expiry) {
		validateObjectKey(objectKey);
		ensureConfigured();

		Duration effectiveExpiry = resolveExpiry(expiry, s3Properties.getDownloadUrlExpiry());
		String bucket = s3Properties.getBucket().trim();

		try {
			GetObjectRequest getRequest = GetObjectRequest.builder()
					.bucket(bucket)
					.key(objectKey)
					.build();

			GetObjectPresignRequest presignRequest = GetObjectPresignRequest.builder()
					.signatureDuration(effectiveExpiry)
					.getObjectRequest(getRequest)
					.build();

			PresignedGetObjectRequest presigned = s3Presigner.presignGetObject(presignRequest);
			Instant expiresAt = presigned.expiration() != null
					? presigned.expiration()
					: Instant.now().plus(effectiveExpiry);
			return new PresignedDownloadUrl(presigned.url().toString(), expiresAt);
		} catch (SdkException ex) {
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

		String bucket = s3Properties.getBucket().trim();
		try {
			HeadObjectResponse response = s3Client.headObject(HeadObjectRequest.builder()
					.bucket(bucket)
					.key(objectKey)
					.build());
			long size = response.contentLength() != null ? response.contentLength() : 0L;
			return Optional.of(new StoredObjectMetadata(bucket, objectKey, size, response.contentType()));
		} catch (NoSuchKeyException ex) {
			return Optional.empty();
		} catch (S3Exception ex) {
			if (isNotFound(ex)) {
				return Optional.empty();
			}
			throw new MediaStorageUnavailableException("Failed to read object metadata from S3.", ex);
		} catch (SdkException ex) {
			throw new MediaStorageUnavailableException("S3 object storage is unavailable.", ex);
		}
	}

	@Override
	public void deleteObject(String objectKey) {
		validateObjectKey(objectKey);
		ensureConfigured();

		String bucket = s3Properties.getBucket().trim();
		try {
			s3Client.deleteObject(DeleteObjectRequest.builder()
					.bucket(bucket)
					.key(objectKey)
					.build());
		} catch (SdkException ex) {
			throw new MediaStorageUnavailableException("Failed to delete object from S3.", ex);
		}
	}

	@Override
	public void putObject(String objectKey, byte[] data, String contentType) {
		validateObjectKey(objectKey);
		Objects.requireNonNull(data, "data must not be null");
		ensureConfigured();

		String bucket = s3Properties.getBucket().trim();
		String resolvedContentType = (contentType != null && !contentType.isBlank())
				? contentType
				: "application/octet-stream";
		try {
			s3Client.putObject(
					PutObjectRequest.builder()
							.bucket(bucket)
							.key(objectKey)
							.contentType(resolvedContentType)
							.contentLength((long) data.length)
							.build(),
					RequestBody.fromBytes(data)
			);
		} catch (SdkException ex) {
			throw new MediaStorageUnavailableException("Failed to upload object to S3.", ex);
		}
	}

	@Override
	public Optional<byte[]> getObjectBytes(String objectKey) {
		validateObjectKey(objectKey);
		ensureConfigured();

		String bucket = s3Properties.getBucket().trim();
		try {
			ResponseBytes<GetObjectResponse> responseBytes = s3Client.getObjectAsBytes(
					GetObjectRequest.builder()
							.bucket(bucket)
							.key(objectKey)
							.build()
			);
			return Optional.of(responseBytes.asByteArray());
		} catch (NoSuchKeyException ex) {
			return Optional.empty();
		} catch (S3Exception ex) {
			if (isNotFound(ex)) {
				return Optional.empty();
			}
			throw new MediaStorageUnavailableException("Failed to read object from S3.", ex);
		} catch (SdkException ex) {
			throw new MediaStorageUnavailableException("S3 object storage is unavailable.", ex);
		}
	}

	private Duration resolveExpiry(Duration requested, Duration fallback) {
		if (requested != null && !requested.isZero() && !requested.isNegative()) {
			return requested;
		}
		return fallback != null && !fallback.isZero() && !fallback.isNegative()
				? fallback
				: Duration.ofMinutes(15);
	}

	private void ensureConfigured() {
		if (!s3Properties.isConfigured()) {
			throw new MediaStorageUnavailableException("Amazon S3 object storage is not configured.");
		}
	}

	private void validateObjectKey(String objectKey) {
		Objects.requireNonNull(objectKey, "objectKey must not be null");
		if (objectKey.isBlank()
				|| objectKey.startsWith("/")
				|| objectKey.contains("\\")
				|| objectKey.contains("..")) {
			throw new IllegalArgumentException("Invalid objectKey.");
		}
	}

	private boolean isNotFound(S3Exception ex) {
		return ex.statusCode() == 404;
	}
}
