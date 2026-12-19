package com.circleup.media.storage;

import java.time.Instant;

/**
 * Application-level presigned download URL metadata returned to callers.
 */
public record PresignedDownloadUrl(
		String url,
		Instant expiresAt
) {
}
