package com.circleup.media.service;

import com.circleup.media.client.GroupMembershipClient;
import com.circleup.media.client.GroupMembershipUnavailableException;
import com.circleup.media.dto.MediaItemResponse;
import com.circleup.media.dto.PagedResponse;
import com.circleup.media.entity.AlbumVisibility;
import com.circleup.media.entity.MediaType;
import com.circleup.media.entity.UploadStatus;
import com.circleup.media.repository.MediaItemAccessView;
import com.circleup.media.repository.MediaRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MediaServiceTest {

	@Mock
	private MediaRepository mediaRepository;

	@Mock
	private GroupMembershipClient groupMembershipClient;

	private MediaService mediaService;
	private UUID groupId;
	private UUID userId;

	@BeforeEach
	void setUp() {
		mediaService = new MediaService(mediaRepository, groupMembershipClient);
		groupId = UUID.randomUUID();
		userId = UUID.randomUUID();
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
}
