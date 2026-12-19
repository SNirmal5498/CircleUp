package com.circleup.media.storage;

/**
 * Application-level metadata for an object stored in object storage.
 */
public record StoredObjectMetadata(
		String bucket,
		String objectKey,
		long sizeBytes,
		String contentType
) {
}
