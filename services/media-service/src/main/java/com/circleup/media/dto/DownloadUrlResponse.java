package com.circleup.media.dto;

import java.time.Instant;
import java.util.UUID;

/**
 * Response returned when generating a temporary presigned media download URL.
 * Excludes internal storage bucket, storage key, and MinIO credentials.
 */
public record DownloadUrlResponse(
		UUID mediaId,
		String downloadUrl,
		Instant expiresAt
) {
}
