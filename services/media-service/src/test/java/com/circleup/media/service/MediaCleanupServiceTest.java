package com.circleup.media.service;

import com.circleup.media.client.GroupMembershipClient;
import com.circleup.media.config.MediaUploadCleanupProperties;
import com.circleup.media.dto.CompleteUploadRequest;
import com.circleup.media.entity.Media;
import com.circleup.media.entity.MediaType;
import com.circleup.media.entity.UploadStatus;
import com.circleup.media.repository.MediaRepository;
import com.circleup.media.storage.MediaStorageClient;
import com.circleup.media.storage.MediaStorageUnavailableException;
import com.circleup.media.storage.StoredObjectMetadata;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@SpringBootTest
@ActiveProfiles("test")
class MediaCleanupServiceTest {

	private static final Instant FIXED_NOW = Instant.parse("2026-12-20T12:00:00Z");

	@Autowired
	private MediaRepository mediaRepository;

	@Autowired
	private MediaService mediaService;

	@Autowired
	private PlatformTransactionManager transactionManager;

	@MockitoBean
	private MediaStorageClient mediaStorageClient;

	@MockitoBean
	private GroupMembershipClient groupMembershipClient;

	private MediaUploadCleanupProperties properties;
	private MediaCleanupService cleanupService;

	@BeforeEach
	void setUp() {
		mediaRepository.deleteAll();
		properties = new MediaUploadCleanupProperties();
		properties.setEnabled(true);
		properties.setPendingExpiration(Duration.ofMinutes(30));
		properties.setFailedRetention(Duration.ofMinutes(30));
		properties.setBatchSize(2);
		cleanupService = new MediaCleanupService(
				mediaRepository,
				mediaStorageClient,
				properties,
				new TransactionTemplate(transactionManager),
				Clock.fixed(FIXED_NOW, ZoneOffset.UTC)
		);
	}

	@Test
	void fencesExpiredPendingAndCleansUpExpiredFailedWhilePreservingActivePendingAndReady() {
		Media expiredPending = saveMedia(UploadStatus.PENDING, FIXED_NOW.minus(Duration.ofMinutes(45)), "expired-pending.jpg");
		Media activePending = saveMedia(UploadStatus.PENDING, FIXED_NOW.minus(Duration.ofMinutes(10)), "active-pending.jpg");
		Media oldReady = saveMedia(UploadStatus.READY, FIXED_NOW.minus(Duration.ofDays(7)), "ready.jpg");
		Media expiredFailed = saveMedia(UploadStatus.FAILED, FIXED_NOW.minus(Duration.ofMinutes(45)), "expired-failed.jpg");

		// Pass 1: fences expiredPending -> FAILED and deletes expiredFailed
		MediaCleanupService.CleanupResult pass1 = cleanupService.cleanupExpiredUploads();
		assertEquals(1, pass1.fencedCount());
		assertEquals(1, pass1.deletedCount());
		assertEquals(0, pass1.failedStorageCount());

		assertEquals(UploadStatus.FAILED, mediaRepository.findById(expiredPending.getId()).orElseThrow().getUploadStatus());
		assertEquals(UploadStatus.PENDING, mediaRepository.findById(activePending.getId()).orElseThrow().getUploadStatus());
		assertEquals(UploadStatus.READY, mediaRepository.findById(oldReady.getId()).orElseThrow().getUploadStatus());
		assertFalse(mediaRepository.existsById(expiredFailed.getId()));
		verify(mediaStorageClient).deleteObject(expiredFailed.getStorageKey());
		verify(mediaStorageClient, never()).deleteObject(oldReady.getStorageKey());

		// Pass 2 after failedRetention elapses: deletes the newly fenced expiredPending record
		MediaCleanupService laterCleanup = new MediaCleanupService(
				mediaRepository,
				mediaStorageClient,
				properties,
				new TransactionTemplate(transactionManager),
				Clock.fixed(FIXED_NOW.plus(Duration.ofMinutes(35)), ZoneOffset.UTC)
		);
		MediaCleanupService.CleanupResult pass2 = laterCleanup.cleanupExpiredUploads();
		assertEquals(1, pass2.deletedCount());
		assertFalse(mediaRepository.existsById(expiredPending.getId()));
		assertTrue(mediaRepository.existsById(oldReady.getId()));
	}

	@Test
	void preservesFailedRecordWhenMinioUnavailableAndSucceedsOnRetry() {
		Media expiredFailed = saveMedia(UploadStatus.FAILED, FIXED_NOW.minus(Duration.ofMinutes(45)), "retry.jpg");

		doThrow(new MediaStorageUnavailableException("MinIO unavailable"))
				.when(mediaStorageClient).deleteObject(expiredFailed.getStorageKey());

		MediaCleanupService.CleanupResult failedAttempt = cleanupService.cleanupExpiredUploads();
		assertEquals(0, failedAttempt.deletedCount());
		assertEquals(1, failedAttempt.failedStorageCount());
		assertTrue(mediaRepository.existsById(expiredFailed.getId()));

		doNothing().when(mediaStorageClient).deleteObject(expiredFailed.getStorageKey());
		MediaCleanupService.CleanupResult retryAttempt = cleanupService.cleanupExpiredUploads();
		assertEquals(1, retryAttempt.deletedCount());
		assertEquals(0, retryAttempt.failedStorageCount());
		assertFalse(mediaRepository.existsById(expiredFailed.getId()));
	}

	@Test
	void fencedPendingRecordCannotBePromotedByCompleteUpload() {
		UUID groupId = UUID.randomUUID();
		UUID userId = UUID.randomUUID();
		Media expiredPending = saveMedia(UploadStatus.PENDING, FIXED_NOW.minus(Duration.ofMinutes(45)), "race.jpg", groupId, userId);

		cleanupService.cleanupExpiredUploads();

		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(true);
		when(mediaStorageClient.getObjectMetadata(anyString()))
				.thenReturn(Optional.of(new StoredObjectMetadata("circleup-media", expiredPending.getStorageKey(), 1024L, "image/jpeg")));

		assertThrows(
				ResourceConflictException.class,
				() -> mediaService.completeUpload(new CompleteUploadRequest(expiredPending.getId()), userId)
		);
		assertEquals(UploadStatus.FAILED, mediaRepository.findById(expiredPending.getId()).orElseThrow().getUploadStatus());
	}

	@Test
	void respectsBatchSizeAcrossRepeatedRuns() {
		Media f1 = saveMedia(UploadStatus.FAILED, FIXED_NOW.minus(Duration.ofMinutes(60)), "b1.jpg");
		Media f2 = saveMedia(UploadStatus.FAILED, FIXED_NOW.minus(Duration.ofMinutes(59)), "b2.jpg");
		Media f3 = saveMedia(UploadStatus.FAILED, FIXED_NOW.minus(Duration.ofMinutes(58)), "b3.jpg");

		// batchSize = 2
		MediaCleanupService.CleanupResult run1 = cleanupService.cleanupExpiredUploads();
		assertEquals(2, run1.deletedCount());
		assertFalse(mediaRepository.existsById(f1.getId()));
		assertFalse(mediaRepository.existsById(f2.getId()));
		assertTrue(mediaRepository.existsById(f3.getId()));

		MediaCleanupService.CleanupResult run2 = cleanupService.cleanupExpiredUploads();
		assertEquals(1, run2.deletedCount());
		assertFalse(mediaRepository.existsById(f3.getId()));

		// Idempotent third run
		MediaCleanupService.CleanupResult run3 = cleanupService.cleanupExpiredUploads();
		assertEquals(0, run3.deletedCount());
	}

	@Test
	void disabledCleanupReturnsImmediatelyWithoutRepositoryOrStorageCalls() {
		MediaRepository mockRepo = mock(MediaRepository.class);
		MediaStorageClient mockStorage = mock(MediaStorageClient.class);
		MediaUploadCleanupProperties disabledProps = new MediaUploadCleanupProperties();
		disabledProps.setEnabled(false);

		MediaCleanupService disabledService = new MediaCleanupService(
				mockRepo,
				mockStorage,
				disabledProps,
				null,
				Clock.fixed(FIXED_NOW, ZoneOffset.UTC)
		);

		MediaCleanupService.CleanupResult result = disabledService.cleanupExpiredUploads();
		assertEquals(0, result.fencedCount());
		assertEquals(0, result.deletedCount());
		assertEquals(0, result.failedStorageCount());
		assertFalse(result.skippedConcurrentRun());
		verifyNoInteractions(mockRepo, mockStorage);
	}

	@Test
	void mixedBatchFailureContinuesProcessingAndPreservesOnlyFailedItem() {
		Media failingItem = saveMedia(UploadStatus.FAILED, FIXED_NOW.minus(Duration.ofMinutes(60)), "fail-1.jpg");
		Media succeedingItem = saveMedia(UploadStatus.FAILED, FIXED_NOW.minus(Duration.ofMinutes(59)), "ok-2.jpg");

		doThrow(new MediaStorageUnavailableException("MinIO transient error"))
				.when(mediaStorageClient).deleteObject(failingItem.getStorageKey());
		doNothing()
				.when(mediaStorageClient).deleteObject(succeedingItem.getStorageKey());

		MediaCleanupService.CleanupResult result = cleanupService.cleanupExpiredUploads();
		assertEquals(1, result.deletedCount());
		assertEquals(1, result.failedStorageCount());
		assertTrue(mediaRepository.existsById(failingItem.getId()));
		assertFalse(mediaRepository.existsById(succeedingItem.getId()));
	}

	private Media saveMedia(UploadStatus status, Instant timestamp, String filename) {
		return saveMedia(status, timestamp, filename, UUID.randomUUID(), UUID.randomUUID());
	}

	private Media saveMedia(UploadStatus status, Instant timestamp, String filename, UUID groupId, UUID userId) {
		Media media = new Media();
		media.setGroupId(groupId);
		media.setUploadedBy(userId);
		media.setMediaType(MediaType.IMAGE);
		media.setOriginalFilename(filename);
		media.setContentType("image/jpeg");
		media.setFileSizeBytes(1024L);
		media.setStorageBucket("circleup-media");
		media.setStorageKey("groups/" + groupId + "/media/" + UUID.randomUUID() + "-" + filename);
		media.setUploadStatus(status);
		media.setCreatedAt(timestamp);
		media.setUpdatedAt(timestamp);
		return mediaRepository.saveAndFlush(media);
	}
}
