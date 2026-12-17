package com.circleup.media.storage;

import java.time.Instant;

/**
 * Application-level presigned upload URL metadata returned to callers.
 */
public record PresignedUploadUrl(
		String url,
		String bucket,
		String objectKey,
		Instant expiresAt
) {
}
