package com.circleup.media.service;

import com.circleup.media.client.GroupMembershipClient;
import com.circleup.media.client.GroupMembershipUnavailableException;
import com.circleup.media.dto.AlbumResponse;
import com.circleup.media.dto.CreateAlbumRequest;
import com.circleup.media.entity.Album;
import com.circleup.media.entity.AlbumVisibility;
import com.circleup.media.repository.AlbumRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AlbumServiceTest {

	@Mock
	private AlbumRepository albumRepository;

	@Mock
	private GroupMembershipClient groupMembershipClient;

	private AlbumService albumService;
	private UUID groupId;
	private UUID userId;

	@BeforeEach
	void setUp() {
		albumService = new AlbumService(albumRepository, groupMembershipClient);
		groupId = UUID.randomUUID();
		userId = UUID.randomUUID();
	}

	@Test
	void createsAlbumWithDefaultVisibilityAndAuthenticatedCreatedBy() {
		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(true);
		when(albumRepository.save(any(Album.class))).thenAnswer(invocation -> {
			Album saved = invocation.getArgument(0);
			saved.setId(UUID.randomUUID());
			saved.setCreatedAt(Instant.now());
			saved.setUpdatedAt(Instant.now());
			return saved;
		});

		CreateAlbumRequest request = new CreateAlbumRequest(groupId, "  College Trip  ", "Photos", null);
		AlbumResponse response = albumService.createAlbum(request, userId);

		ArgumentCaptor<Album> captor = ArgumentCaptor.forClass(Album.class);
		verify(albumRepository).save(captor.capture());
		Album persisted = captor.getValue();

		assertEquals(groupId, persisted.getGroupId());
		assertEquals(userId, persisted.getCreatedBy());
		assertEquals("College Trip", persisted.getTitle());
		assertEquals("Photos", persisted.getDescription());
		assertEquals(AlbumVisibility.GROUP_MEMBERS, persisted.getVisibility());

		assertEquals(userId, response.createdBy());
		assertEquals(AlbumVisibility.GROUP_MEMBERS, response.visibility());
	}

	@Test
	void createsAlbumWithExplicitPrivateVisibility() {
		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(true);
		when(albumRepository.save(any(Album.class))).thenAnswer(invocation -> invocation.getArgument(0));

		CreateAlbumRequest request = new CreateAlbumRequest(groupId, "Private Album", null, AlbumVisibility.PRIVATE);
		AlbumResponse response = albumService.createAlbum(request, userId);

		assertEquals(AlbumVisibility.PRIVATE, response.visibility());
	}

	@Test
	void rejectsNonMember() {
		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(false);

		CreateAlbumRequest request = new CreateAlbumRequest(groupId, "Trip", null, null);

		assertThrows(GroupAccessDeniedException.class, () -> albumService.createAlbum(request, userId));
		verify(albumRepository, never()).save(any());
	}

	@Test
	void propagatesMembershipVerificationUnavailable() {
		when(groupMembershipClient.isGroupMember(groupId, userId))
				.thenThrow(new GroupMembershipUnavailableException("Group Service unavailable"));

		CreateAlbumRequest request = new CreateAlbumRequest(groupId, "Trip", null, null);

		assertThrows(GroupMembershipUnavailableException.class, () -> albumService.createAlbum(request, userId));
		verify(albumRepository, never()).save(any());
	}
}
