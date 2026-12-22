package com.circleup.media.storage;

import java.time.Duration;
import java.util.Optional;

/**
 * Storage abstraction decoupling Media Service business logic from MinIO SDK types.
 */
public interface MediaStorageClient {

	/**
	 * Generates a presigned HTTP PUT URL using the browser-accessible public endpoint.
	 */
	PresignedUploadUrl generatePresignedPutUrl(String objectKey, String contentType, Duration expiry);

	/**
	 * Generates a presigned HTTP GET URL using the browser-accessible public endpoint.
	 */
	PresignedDownloadUrl generatePresignedGetUrl(String objectKey, Duration expiry);

	/**
	 * Checks whether an object exists in the configured bucket using the internal endpoint.
	 */
	boolean objectExists(String objectKey);

	/**
	 * Reads size and content-type metadata for an existing object, or empty if the object does not exist.
	 */
	Optional<StoredObjectMetadata> getObjectMetadata(String objectKey);

	/**
	 * Deletes an object from the configured bucket using the internal endpoint.
	 */
	void deleteObject(String objectKey);

	/**
	 * Uploads raw bytes directly to the configured bucket using the internal endpoint.
	 */
	default void putObject(String objectKey, byte[] data, String contentType) {
		throw new UnsupportedOperationException("putObject is not implemented by this storage client");
	}

	/**
	 * Reads raw bytes for an existing object from the configured bucket, or empty if absent.
	 */
	default Optional<byte[]> getObjectBytes(String objectKey) {
		return Optional.empty();
	}
}
