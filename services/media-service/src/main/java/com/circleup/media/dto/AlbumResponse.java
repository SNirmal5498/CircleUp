package com.circleup.media.dto;

import com.circleup.media.entity.Album;
import com.circleup.media.entity.AlbumVisibility;

import java.time.Instant;
import java.util.UUID;

/**
 * API response representation of a media album.
 */
public record AlbumResponse(
		UUID id,
		UUID groupId,
		UUID createdBy,
		String title,
		String description,
		AlbumVisibility visibility,
		Instant createdAt,
		Instant updatedAt
) {
	public static AlbumResponse from(Album album) {
		return new AlbumResponse(
				album.getId(),
				album.getGroupId(),
				album.getCreatedBy(),
				album.getTitle(),
				album.getDescription(),
				album.getVisibility(),
				album.getCreatedAt(),
				album.getUpdatedAt()
		);
	}
}
