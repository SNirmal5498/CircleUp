package com.circleup.media.dto;

import com.circleup.media.entity.AlbumVisibility;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/**
 * Request payload for creating a media album.
 */
public record CreateAlbumRequest(
		@NotNull(message = "groupId is required")
		UUID groupId,

		@NotBlank(message = "title is required")
		@Size(max = 150, message = "title must not exceed 150 characters")
		String title,

		@Size(max = 1000, message = "description must not exceed 1000 characters")
		String description,

		AlbumVisibility visibility
) {
}
