package com.circleup.media.dto;

import com.circleup.media.entity.MediaType;
import com.circleup.media.entity.UploadStatus;

import java.time.Instant;
import java.util.UUID;

/**
 * Public API representation of a media item without internal storage bucket/key details.
 */
public record MediaItemResponse(
		UUID id,
		UUID albumId,
		UUID groupId,
		UUID uploadedBy,
		MediaType mediaType,
		String originalFilename,
		String contentType,
		Long fileSizeBytes,
		UploadStatus uploadStatus,
		String caption,
		Instant createdAt
) {
}
