package com.circleup.media.service;

import com.circleup.media.client.GroupMembershipClient;
import com.circleup.media.client.GroupMembershipUnavailableException;
import com.circleup.media.config.MediaUploadProperties;
import com.circleup.media.config.MediaUploadProperties.MediaTypeUploadRule;
import com.circleup.media.config.MinioProperties;
import com.circleup.media.dto.CompleteUploadRequest;
import com.circleup.media.dto.CreateUploadUrlRequest;
import com.circleup.media.dto.DownloadUrlResponse;
import com.circleup.media.dto.MediaItemResponse;
import com.circleup.media.dto.PageResponse;
import com.circleup.media.dto.PagedResponse;
import com.circleup.media.dto.UploadUrlResponse;
import com.circleup.media.entity.Album;
import com.circleup.media.entity.AlbumVisibility;
import com.circleup.media.entity.Media;
import com.circleup.media.entity.MediaType;
import com.circleup.media.entity.UploadStatus;
import com.circleup.media.repository.AlbumRepository;
import com.circleup.media.repository.MediaDownloadView;
import com.circleup.media.repository.MediaItemAccessView;
import com.circleup.media.repository.MediaRepository;
import com.circleup.media.storage.MediaStorageClient;
import com.circleup.media.storage.MediaStorageUnavailableException;
import com.circleup.media.storage.PresignedDownloadUrl;
import com.circleup.media.storage.PresignedUploadUrl;
import com.circleup.media.storage.StoredObjectMetadata;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MediaServiceTest {

	@Mock
	private MediaRepository mediaRepository;

	@Mock
	private AlbumRepository albumRepository;

	@Mock
	private GroupMembershipClient groupMembershipClient;

	@Mock
	private MediaStorageClient mediaStorageClient;

	private MediaUploadProperties uploadProperties;
	private MinioProperties minioProperties;
	private MediaService mediaService;
	private UUID groupId;
	private UUID userId;

	@BeforeEach
	void setUp() {
		uploadProperties = new MediaUploadProperties();
		minioProperties = new MinioProperties();
		minioProperties.setBucket("circleup-media");
		minioProperties.setPresignedUrlExpiry(Duration.ofMinutes(15));
		minioProperties.setDownloadUrlExpiry(Duration.ofMinutes(15));

		mediaService = new MediaService(
				mediaRepository,
				albumRepository,
				groupMembershipClient,
				mediaStorageClient,
				new MediaUploadValidator(uploadProperties),
				minioProperties
		);
		groupId = UUID.randomUUID();
		userId = UUID.randomUUID();
	}

	@Test
	void initiatesVideoUploadWhenVideoConfigurationIsPresent() {
		uploadProperties.setVideo(new MediaTypeUploadRule(List.of("video/mp4"), 50L * 1024 * 1024));
		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(true);
		when(mediaRepository.saveAndFlush(any(Media.class))).thenAnswer(invocation -> {
			Media saved = invocation.getArgument(0);
			saved.setId(UUID.randomUUID());
			return saved;
		});
		Instant expiresAt = Instant.now().plus(Duration.ofMinutes(15));
		when(mediaStorageClient.generatePresignedPutUrl(any(), eq("video/mp4"), eq(Duration.ofMinutes(15))))
				.thenReturn(new PresignedUploadUrl("https://cdn.circleup.local/upload", "circleup-media", "k", expiresAt));

		CreateUploadUrlRequest request = new CreateUploadUrlRequest(
				groupId, null, "../trip/clip.mp4", "VIDEO/MP4", 1024L * 1024, MediaType.VIDEO, "Trip clip"
		);
		UploadUrlResponse response = mediaService.initiateUpload(request, userId, false);

		assertEquals("https://cdn.circleup.local/upload", response.uploadUrl());
		assertEquals("video/mp4", response.requiredHeaders().get("Content-Type"));
		assertEquals(UploadStatus.PENDING, response.uploadStatus());
	}

	@Test
	void deletesPendingRecordWhenPresignedUrlGenerationFails() {
		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(true);
		when(mediaRepository.saveAndFlush(any(Media.class))).thenAnswer(invocation -> {
			Media saved = invocation.getArgument(0);
			saved.setId(UUID.randomUUID());
			return saved;
		});
		when(mediaStorageClient.generatePresignedPutUrl(any(), any(), any()))
				.thenThrow(new MediaStorageUnavailableException("Storage offline"));

		CreateUploadUrlRequest request = new CreateUploadUrlRequest(
				groupId, null, "photo.jpg", "image/jpeg", 2048L, MediaType.IMAGE, null
		);

		assertThrows(MediaStorageUnavailableException.class, () -> mediaService.initiateUpload(request, userId, false));
		verify(mediaRepository).delete(any(Media.class));
	}

	@Test
	void completesPendingUploadWhenStorageMetadataMatches() {
		UUID mediaId = UUID.randomUUID();
		Media pending = new Media();
		pending.setId(mediaId);
		pending.setGroupId(groupId);
		pending.setUploadedBy(userId);
		pending.setMediaType(MediaType.IMAGE);
		pending.setOriginalFilename("photo.jpg");
		pending.setContentType("image/jpeg");
		pending.setFileSizeBytes(2048L);
		pending.setStorageBucket("circleup-media");
		pending.setStorageKey("groups/" + groupId + "/media/key.jpg");
		pending.setUploadStatus(UploadStatus.PENDING);

		when(mediaRepository.findByIdForUpdate(mediaId)).thenReturn(Optional.of(pending));
		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(true);
		when(mediaStorageClient.getObjectMetadata(pending.getStorageKey()))
				.thenReturn(Optional.of(new StoredObjectMetadata("circleup-media", pending.getStorageKey(), 2048L, "image/jpeg")));
		when(mediaRepository.saveAndFlush(any(Media.class))).thenAnswer(invocation -> invocation.getArgument(0));

		MediaItemResponse response = mediaService.completeUpload(new CompleteUploadRequest(mediaId), userId);

		assertEquals(UploadStatus.READY, response.uploadStatus());
		assertEquals(mediaId, response.id());
	}

	@Test
	void listsVisibleMediaForRegularMember() {
		MediaItemResponse item = new MediaItemResponse(
				UUID.randomUUID(), null, groupId, userId, MediaType.IMAGE,
				"photo.jpg", "image/jpeg", 1024L, UploadStatus.READY, "Trip", Instant.now()
		);
		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(true);
		when(mediaRepository.findVisibleMediaForMember(eq(groupId), eq(userId), eq(PageRequest.of(0, 20))))
				.thenReturn(new PageImpl<>(List.of(item), PageRequest.of(0, 20), 1));

		PagedResponse<MediaItemResponse> response = mediaService.listGroupMedia(groupId, userId, false, 0, 20);

		assertEquals(1, response.items().size());
		assertEquals(1, response.totalItems());
		verify(mediaRepository, never()).findAllMediaByGroupId(any(), any());
	}

	@Test
	void listsAllMediaForVerifiedRoleAdmin() {
		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(true);
		when(mediaRepository.findAllMediaByGroupId(eq(groupId), eq(PageRequest.of(0, 100))))
				.thenReturn(new PageImpl<>(List.of(), PageRequest.of(0, 100), 0));

		PagedResponse<MediaItemResponse> response = mediaService.listGroupMedia(groupId, userId, true, 0, 100);

		assertEquals(0, response.items().size());
		verify(mediaRepository, never()).findVisibleMediaForMember(any(), any(), any());
	}

	@Test
	void rejectsInvalidPaginationParametersBeforeCallingRepository() {
		assertThrows(InvalidRequestException.class, () -> mediaService.listGroupMedia(groupId, userId, false, -1, 20));
		assertThrows(InvalidRequestException.class, () -> mediaService.listGroupMedia(groupId, userId, false, 0, 0));
		assertThrows(InvalidRequestException.class, () -> mediaService.listGroupMedia(groupId, userId, false, 0, 101));
		verify(groupMembershipClient, never()).isGroupMember(any(), any());
	}

	@Test
	void rejectsNonMemberAndPropagatesMembershipUnavailable() {
		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(false);
		assertThrows(GroupAccessDeniedException.class, () -> mediaService.listGroupMedia(groupId, userId, false, 0, 20));

		when(groupMembershipClient.isGroupMember(groupId, userId))
				.thenThrow(new GroupMembershipUnavailableException("Unavailable"));
		assertThrows(GroupMembershipUnavailableException.class,
				() -> mediaService.listGroupMedia(groupId, userId, false, 0, 20));
	}

	@Test
	void getMediaItemByIdThrowsNotFoundWhenMissing() {
		UUID mediaId = UUID.randomUUID();
		when(mediaRepository.findMediaItemAccessById(mediaId)).thenReturn(Optional.empty());

		assertThrows(ResourceNotFoundException.class, () -> mediaService.getMediaItemById(mediaId, userId, false));
	}

	@Test
	void getMediaItemByIdAllowsAlbumCreatorForPrivateAlbum() {
		UUID mediaId = UUID.randomUUID();
		UUID otherUploader = UUID.randomUUID();
		MediaItemResponse item = new MediaItemResponse(
				mediaId, UUID.randomUUID(), groupId, otherUploader, MediaType.IMAGE,
				"photo.jpg", "image/jpeg", 1024L, UploadStatus.READY, "Trip", Instant.now()
		);
		MediaItemAccessView view = new MediaItemAccessView(item, AlbumVisibility.PRIVATE, userId);

		when(mediaRepository.findMediaItemAccessById(mediaId)).thenReturn(Optional.of(view));
		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(true);

		MediaItemResponse result = mediaService.getMediaItemById(mediaId, userId, false);
		assertEquals(mediaId, result.id());
		assertTrue(result.albumId() != null);
	}

	@Test
	void getMediaItemByIdDeniesOtherMemberForPrivateAlbum() {
		UUID mediaId = UUID.randomUUID();
		MediaItemResponse item = new MediaItemResponse(
				mediaId, UUID.randomUUID(), groupId, UUID.randomUUID(), MediaType.IMAGE,
				"photo.jpg", "image/jpeg", 1024L, UploadStatus.READY, "Trip", Instant.now()
		);
		MediaItemAccessView view = new MediaItemAccessView(item, AlbumVisibility.PRIVATE, UUID.randomUUID());

		when(mediaRepository.findMediaItemAccessById(mediaId)).thenReturn(Optional.of(view));
		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(true);

		assertThrows(GroupAccessDeniedException.class, () -> mediaService.getMediaItemById(mediaId, userId, false));
	}

	@Test
	void deleteMediaItemDeletesObjectAndMetadataForUploader() {
		UUID mediaId = UUID.randomUUID();
		Media media = new Media();
		media.setId(mediaId);
		media.setGroupId(groupId);
		media.setUploadedBy(userId);
		media.setUploadStatus(UploadStatus.READY);
		media.setStorageKey("groups/" + groupId + "/media/1.jpg");

		when(mediaRepository.findByIdForUpdate(mediaId)).thenReturn(Optional.of(media));
		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(true);
		when(mediaRepository.saveAndFlush(media)).thenReturn(media);
		when(mediaRepository.deleteFailedByMediaId(mediaId)).thenReturn(1);

		mediaService.deleteMediaItem(mediaId, userId, false);

		assertEquals(UploadStatus.FAILED, media.getUploadStatus());
		verify(mediaStorageClient).deleteObject(media.getStorageKey());
		verify(mediaRepository).deleteFailedByMediaId(mediaId);
	}

	@Test
	void deleteMediaItemPreservesMetadataWhenMinioFails() {
		UUID mediaId = UUID.randomUUID();
		Media media = new Media();
		media.setId(mediaId);
		media.setGroupId(groupId);
		media.setUploadedBy(userId);
		media.setUploadStatus(UploadStatus.READY);
		media.setStorageKey("groups/" + groupId + "/media/1.jpg");

		when(mediaRepository.findByIdForUpdate(mediaId)).thenReturn(Optional.of(media));
		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(true);
		when(mediaRepository.saveAndFlush(media)).thenReturn(media);
		doThrow(new MediaStorageUnavailableException("MinIO down"))
				.when(mediaStorageClient).deleteObject(media.getStorageKey());

		assertThrows(MediaStorageUnavailableException.class, () -> mediaService.deleteMediaItem(mediaId, userId, false));
		assertEquals(UploadStatus.FAILED, media.getUploadStatus());
		verify(mediaRepository, never()).deleteFailedByMediaId(any());
	}

	@Test
	void deleteMediaItemHandlesConcurrentDeletionGracefully() {
		UUID mediaId = UUID.randomUUID();
		Media media = new Media();
		media.setId(mediaId);
		media.setGroupId(groupId);
		media.setUploadedBy(userId);
		media.setUploadStatus(UploadStatus.READY);
		media.setStorageKey("groups/" + groupId + "/media/1.jpg");

		when(mediaRepository.findByIdForUpdate(mediaId)).thenReturn(Optional.of(media));
		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(true);
		when(mediaRepository.saveAndFlush(media)).thenReturn(media);
		when(mediaRepository.deleteFailedByMediaId(mediaId)).thenReturn(0);

		assertThrows(ResourceNotFoundException.class, () -> mediaService.deleteMediaItem(mediaId, userId, false));
	}

	@Test
	void cancelUploadFencesPendingToFailedAndDeletesObjectAndMetadata() {
		UUID mediaId = UUID.randomUUID();
		Media media = new Media();
		media.setId(mediaId);
		media.setGroupId(groupId);
		media.setUploadedBy(userId);
		media.setUploadStatus(UploadStatus.PENDING);
		media.setStorageKey("groups/" + groupId + "/media/pending.jpg");

		when(mediaRepository.findByIdForUpdate(mediaId)).thenReturn(Optional.of(media));
		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(true);
		when(mediaRepository.saveAndFlush(media)).thenReturn(media);
		when(mediaRepository.deleteFailedByMediaId(mediaId)).thenReturn(1);

		mediaService.cancelUpload(mediaId, userId, false);

		assertEquals(UploadStatus.FAILED, media.getUploadStatus());
		verify(mediaStorageClient).deleteObject(media.getStorageKey());
		verify(mediaRepository).deleteFailedByMediaId(mediaId);
	}

	@Test
	void cancelUploadRejectsReadyUploadWithConflict() {
		UUID mediaId = UUID.randomUUID();
		Media media = new Media();
		media.setId(mediaId);
		media.setGroupId(groupId);
		media.setUploadedBy(userId);
		media.setUploadStatus(UploadStatus.READY);

		when(mediaRepository.findByIdForUpdate(mediaId)).thenReturn(Optional.of(media));
		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(true);

		assertThrows(ResourceConflictException.class, () -> mediaService.cancelUpload(mediaId, userId, false));
		verify(mediaStorageClient, never()).deleteObject(any());
	}

	@Test
	void cancelUploadRejectsNonUploaderNonAdminAndPreservesFailedOnMinioOutage() {
		UUID mediaId = UUID.randomUUID();
		UUID otherUser = UUID.randomUUID();
		Media media = new Media();
		media.setId(mediaId);
		media.setGroupId(groupId);
		media.setUploadedBy(userId);
		media.setUploadStatus(UploadStatus.PENDING);
		media.setStorageKey("groups/" + groupId + "/media/pending.jpg");

		when(mediaRepository.findByIdForUpdate(mediaId)).thenReturn(Optional.of(media));
		when(groupMembershipClient.isGroupMember(groupId, otherUser)).thenReturn(true);
		assertThrows(GroupAccessDeniedException.class, () -> mediaService.cancelUpload(mediaId, otherUser, false));

		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(true);
		when(mediaRepository.saveAndFlush(media)).thenReturn(media);
		doThrow(new MediaStorageUnavailableException("MinIO down"))
				.when(mediaStorageClient).deleteObject(media.getStorageKey());

		assertThrows(MediaStorageUnavailableException.class, () -> mediaService.cancelUpload(mediaId, userId, false));
		assertEquals(UploadStatus.FAILED, media.getUploadStatus());
		verify(mediaRepository, never()).deleteFailedByMediaId(any());
	}

	@Test
	void cancelUploadAllowsVerifiedMemberAdminAndRejectsNonMemberAdmin() {
		UUID mediaId = UUID.randomUUID();
		UUID adminId = UUID.randomUUID();
		Media media = new Media();
		media.setId(mediaId);
		media.setGroupId(groupId);
		media.setUploadedBy(userId);
		media.setUploadStatus(UploadStatus.PENDING);
		media.setStorageKey("groups/" + groupId + "/media/admin-cancel.jpg");

		when(mediaRepository.findByIdForUpdate(mediaId)).thenReturn(Optional.of(media));

		// Non-member ROLE_ADMIN must be rejected with 403
		when(groupMembershipClient.isGroupMember(groupId, adminId)).thenReturn(false);
		assertThrows(GroupAccessDeniedException.class, () -> mediaService.cancelUpload(mediaId, adminId, true));
		verify(groupMembershipClient).isGroupMember(groupId, adminId);
		verify(mediaStorageClient, never()).deleteObject(any());

		// Verified group-member ROLE_ADMIN can cancel another member's PENDING upload
		when(groupMembershipClient.isGroupMember(groupId, adminId)).thenReturn(true);
		when(mediaRepository.saveAndFlush(media)).thenReturn(media);
		when(mediaRepository.deleteFailedByMediaId(mediaId)).thenReturn(1);

		mediaService.cancelUpload(mediaId, adminId, true);

		assertEquals(UploadStatus.FAILED, media.getUploadStatus());
		verify(mediaStorageClient).deleteObject(media.getStorageKey());
		verify(mediaRepository).deleteFailedByMediaId(mediaId);
	}

	@Test
	void listAlbumMediaThrowsNotFoundWhenAlbumMissing() {
		UUID albumId = UUID.randomUUID();
		when(albumRepository.findById(albumId)).thenReturn(Optional.empty());

		assertThrows(ResourceNotFoundException.class, () -> mediaService.listAlbumMedia(albumId, userId, false, 0, 20));
	}

	@Test
	void listAlbumMediaEnforcesPrivateAlbumVisibilityAndReturnsPageResponse() {
		UUID albumId = UUID.randomUUID();
		UUID creatorId = UUID.randomUUID();
		Album privateAlbum = new Album();
		privateAlbum.setId(albumId);
		privateAlbum.setGroupId(groupId);
		privateAlbum.setCreatedBy(creatorId);
		privateAlbum.setVisibility(AlbumVisibility.PRIVATE);

		when(albumRepository.findById(albumId)).thenReturn(Optional.of(privateAlbum));
		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(true);

		assertThrows(GroupAccessDeniedException.class,
				() -> mediaService.listAlbumMedia(albumId, userId, false, 0, 20));

		when(mediaRepository.findReadyMediaByAlbumId(eq(albumId), eq(PageRequest.of(0, 20))))
				.thenReturn(new PageImpl<>(List.of(), PageRequest.of(0, 20), 0));

		PageResponse<MediaItemResponse> adminResult = mediaService.listAlbumMedia(albumId, userId, true, 0, 20);
		assertEquals(0, adminResult.content().size());
		assertEquals(0L, adminResult.totalElements());
	}

	@Test
	void generateDownloadUrlReturnsPresignedUrlForReadyMediaAndRejectsNonReady() {
		UUID mediaId = UUID.randomUUID();
		String storageKey = "groups/" + groupId + "/media/file.jpg";
		Instant expiresAt = Instant.now().plus(Duration.ofMinutes(15));

		MediaDownloadView readyView = new MediaDownloadView(
				mediaId, groupId, userId, AlbumVisibility.GROUP_MEMBERS, userId, UploadStatus.READY, storageKey
		);
		when(mediaRepository.findMediaDownloadViewById(mediaId)).thenReturn(Optional.of(readyView));
		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(true);
		when(mediaStorageClient.generatePresignedGetUrl(storageKey, Duration.ofMinutes(15)))
				.thenReturn(new PresignedDownloadUrl("https://cdn.circleup.local/download", expiresAt));

		DownloadUrlResponse response = mediaService.generateDownloadUrl(mediaId, userId, false);
		assertEquals(mediaId, response.mediaId());
		assertEquals("https://cdn.circleup.local/download", response.downloadUrl());
		assertEquals(expiresAt, response.expiresAt());

		MediaDownloadView pendingView = new MediaDownloadView(
				mediaId, groupId, userId, null, null, UploadStatus.PENDING, storageKey
		);
		when(mediaRepository.findMediaDownloadViewById(mediaId)).thenReturn(Optional.of(pendingView));
		assertThrows(ResourceConflictException.class, () -> mediaService.generateDownloadUrl(mediaId, userId, false));
	}
}
