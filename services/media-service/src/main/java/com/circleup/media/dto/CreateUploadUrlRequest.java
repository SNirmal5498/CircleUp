package com.circleup.media.dto;

import com.circleup.media.entity.MediaType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/**
 * Request payload for initiating a presigned media upload.
 */
public record CreateUploadUrlRequest(
		@NotNull(message = "groupId is required")
		UUID groupId,

		UUID albumId,

		@NotBlank(message = "originalFilename is required")
		@Size(max = 255, message = "originalFilename must not exceed 255 characters")
		String originalFilename,

		@NotBlank(message = "contentType is required")
		@Size(max = 100, message = "contentType must not exceed 100 characters")
		String contentType,

		@NotNull(message = "fileSizeBytes is required")
		@Positive(message = "fileSizeBytes must be greater than 0")
		Long fileSizeBytes,

		@NotNull(message = "mediaType is required")
		MediaType mediaType,

		@Size(max = 500, message = "caption must not exceed 500 characters")
		String caption
) {
}
