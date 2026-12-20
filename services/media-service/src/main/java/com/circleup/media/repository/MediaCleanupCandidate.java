package com.circleup.media.repository;

import java.util.UUID;

/**
 * Minimal projection for cleanup of expired or failed media uploads.
 */
public record MediaCleanupCandidate(
		UUID id,
		String storageKey
) {
}
