package com.circleup.media.repository;

import com.circleup.media.dto.MediaItemResponse;
import com.circleup.media.entity.AlbumVisibility;

import java.util.UUID;

/**
 * Projection combining public media metadata with parent album visibility fields for single-query authorization.
 */
public record MediaItemAccessView(
		MediaItemResponse item,
		AlbumVisibility albumVisibility,
		UUID albumCreatedBy
) {
}
