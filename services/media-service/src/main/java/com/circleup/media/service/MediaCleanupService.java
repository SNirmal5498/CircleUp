package com.circleup.media.service;

import com.circleup.media.config.MediaUploadCleanupProperties;
import com.circleup.media.repository.MediaCleanupCandidate;
import com.circleup.media.repository.MediaRepository;
import com.circleup.media.storage.MediaStorageClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Cleans up expired PENDING and retention-expired FAILED uploads without holding
 * database transactions open during MinIO network operations.
 */
@Service
public class MediaCleanupService {

	private static final Logger log = LoggerFactory.getLogger(MediaCleanupService.class);

	private final MediaRepository mediaRepository;
	private final MediaStorageClient mediaStorageClient;
	private final MediaUploadCleanupProperties cleanupProperties;
	private final TransactionTemplate transactionTemplate;
	private final Clock clock;
	private final AtomicBoolean running = new AtomicBoolean(false);

	@Autowired
	public MediaCleanupService(
			MediaRepository mediaRepository,
			MediaStorageClient mediaStorageClient,
			MediaUploadCleanupProperties cleanupProperties,
			PlatformTransactionManager transactionManager
	) {
		this(
				mediaRepository,
				mediaStorageClient,
				cleanupProperties,
				new TransactionTemplate(Objects.requireNonNull(transactionManager, "transactionManager must not be null")),
				Clock.systemUTC()
		);
	}

	/**
	 * Package/test-accessible constructor supporting deterministic Clock and TransactionTemplate injection.
	 */
	public MediaCleanupService(
			MediaRepository mediaRepository,
			MediaStorageClient mediaStorageClient,
			MediaUploadCleanupProperties cleanupProperties,
			TransactionTemplate transactionTemplate,
			Clock clock
	) {
		this.mediaRepository = Objects.requireNonNull(mediaRepository, "mediaRepository must not be null");
		this.mediaStorageClient = Objects.requireNonNull(mediaStorageClient, "mediaStorageClient must not be null");
		this.cleanupProperties = Objects.requireNonNull(cleanupProperties, "cleanupProperties must not be null");
		this.transactionTemplate = transactionTemplate;
		this.clock = Objects.requireNonNull(clock, "clock must not be null");
	}

	/**
	 * Executes one idempotent cleanup pass:
	 * 1. Fences expired PENDING rows to FAILED in a short transaction so completeUpload cannot promote them.
	 * 2. Loads retention-expired FAILED candidates.
	 * 3. Deletes each MinIO object outside any transaction, then deletes the DB row only if still FAILED.
	 */
	public CleanupResult cleanupExpiredUploads() {
		if (!cleanupProperties.isEnabled()) {
			return new CleanupResult(0, 0, 0, false);
		}
		if (!running.compareAndSet(false, true)) {
			log.debug("Skipping media upload cleanup because another pass is already running.");
			return new CleanupResult(0, 0, 0, true);
		}

		try {
			int batchSize = Math.max(1, cleanupProperties.getBatchSize());
			Instant now = clock.instant();
			Instant pendingCutoff = now.minus(cleanupProperties.getPendingExpiration());
			Instant failedCutoff = now.minus(cleanupProperties.getFailedRetention());

			int fencedCount = fenceExpiredPendingBatch(pendingCutoff, now, batchSize);
			List<MediaCleanupCandidate> candidates = mediaRepository.findExpiredFailedCandidates(
					failedCutoff,
					PageRequest.of(0, batchSize)
			);

			int deletedCount = 0;
			int failedStorageCount = 0;

			for (MediaCleanupCandidate candidate : candidates) {
				try {
					mediaStorageClient.deleteObject(candidate.storageKey());
					int deleted = mediaRepository.deleteFailedByMediaId(candidate.id());
					if (deleted > 0) {
						deletedCount += deleted;
					}
				} catch (RuntimeException ex) {
					failedStorageCount++;
					log.warn(
							"Preserving FAILED media record {} for retry because storage deletion failed: {}",
							candidate.id(),
							ex.getMessage()
					);
				}
			}

			return new CleanupResult(fencedCount, deletedCount, failedStorageCount, false);
		} finally {
			running.set(false);
		}
	}

	private int fenceExpiredPendingBatch(Instant pendingCutoff, Instant now, int batchSize) {
		Integer result = executeInTransaction(() -> {
			List<UUID> expiredIds = mediaRepository.findExpiredPendingIds(
					pendingCutoff,
					PageRequest.of(0, batchSize)
			);
			if (expiredIds.isEmpty()) {
				return 0;
			}
			return mediaRepository.fencePendingToFailed(expiredIds, now);
		});
		return result != null ? result : 0;
	}

	private <T> T executeInTransaction(java.util.function.Supplier<T> action) {
		if (transactionTemplate == null) {
			return action.get();
		}
		return transactionTemplate.execute(status -> action.get());
	}

	public record CleanupResult(
			int fencedCount,
			int deletedCount,
			int failedStorageCount,
			boolean skippedConcurrentRun
	) {
	}
}
