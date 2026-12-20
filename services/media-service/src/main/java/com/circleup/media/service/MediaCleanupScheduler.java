package com.circleup.media.service;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Periodic trigger for abandoned-upload cleanup.
 */
@Component
@ConditionalOnProperty(
		prefix = "circleup.media.cleanup",
		name = "enabled",
		havingValue = "true",
		matchIfMissing = true
)
public class MediaCleanupScheduler {

	private final MediaCleanupService mediaCleanupService;

	public MediaCleanupScheduler(MediaCleanupService mediaCleanupService) {
		this.mediaCleanupService = mediaCleanupService;
	}

	@Scheduled(
			fixedDelayString = "${circleup.media.cleanup.cleanup-interval:15m}",
			initialDelayString = "${circleup.media.cleanup.cleanup-interval:15m}"
	)
	public void runCleanup() {
		mediaCleanupService.cleanupExpiredUploads();
	}
}
