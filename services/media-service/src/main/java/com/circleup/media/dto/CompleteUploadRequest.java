package com.circleup.media.dto;

import jakarta.validation.constraints.NotNull;

import java.util.UUID;

/**
 * Request payload for completing and verifying an uploaded media object.
 */
public record CompleteUploadRequest(
		@NotNull(message = "mediaId is required")
		UUID mediaId
) {
}
