package com.circleup.media.dto;

import com.circleup.media.entity.UploadStatus;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Response returned when initiating a presigned upload.
 * Excludes internal storage bucket, storage key, and MinIO credentials.
 */
public record UploadUrlResponse(
		UUID mediaId,
		String uploadUrl,
		Map<String, String> requiredHeaders,
		Instant expiresAt,
		UploadStatus uploadStatus
) {
}
