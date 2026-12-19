package com.circleup.media.repository;

import java.util.UUID;

/**
 * Internal projection used for authorization and MinIO object cleanup during media deletion.
 */
public record MediaDeleteView(
		UUID id,
		UUID groupId,
		UUID uploadedBy,
		UUID albumCreatedBy,
		String storageKey
) {
}
