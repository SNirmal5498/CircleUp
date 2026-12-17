package com.circleup.media.service;

import com.circleup.media.client.GroupMembershipClient;
import com.circleup.media.client.GroupMembershipUnavailableException;
import com.circleup.media.dto.AlbumResponse;
import com.circleup.media.dto.CreateAlbumRequest;
import com.circleup.media.dto.UpdateAlbumRequest;
import com.circleup.media.entity.Album;
import com.circleup.media.entity.AlbumVisibility;
import com.circleup.media.repository.AlbumRepository;
import com.circleup.media.repository.MediaRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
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
	private MediaRepository mediaRepository;

	@Mock
	private GroupMembershipClient groupMembershipClient;

	private AlbumService albumService;
	private UUID groupId;
	private UUID userId;

	@BeforeEach
	void setUp() {
		albumService = new AlbumService(albumRepository, mediaRepository, groupMembershipClient);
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

	@Test
	void listsVisibleAlbumsForRegularGroupMember() {
		Album album = new Album();
		album.setId(UUID.randomUUID());
		album.setGroupId(groupId);
		album.setCreatedBy(userId);
		album.setTitle("Visible");
		album.setVisibility(AlbumVisibility.GROUP_MEMBERS);

		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(true);
		when(albumRepository.findVisibleAlbumsForMember(groupId, userId)).thenReturn(List.of(album));

		List<AlbumResponse> result = albumService.listGroupAlbums(groupId, userId, false);

		assertEquals(1, result.size());
		assertEquals("Visible", result.get(0).title());
		verify(albumRepository, never()).findByGroupIdOrderByCreatedAtDesc(any());
	}

	@Test
	void listsAllAlbumsInGroupForRoleAdmin() {
		Album privateAlbum = new Album();
		privateAlbum.setId(UUID.randomUUID());
		privateAlbum.setGroupId(groupId);
		privateAlbum.setCreatedBy(UUID.randomUUID());
		privateAlbum.setTitle("Other Private");
		privateAlbum.setVisibility(AlbumVisibility.PRIVATE);

		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(true);
		when(albumRepository.findByGroupIdOrderByCreatedAtDesc(groupId)).thenReturn(List.of(privateAlbum));

		List<AlbumResponse> result = albumService.listGroupAlbums(groupId, userId, true);

		assertEquals(1, result.size());
		assertEquals(AlbumVisibility.PRIVATE, result.get(0).visibility());
		verify(albumRepository, never()).findVisibleAlbumsForMember(any(), any());
	}

	@Test
	void listGroupAlbumsRejectsNonMember() {
		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(false);

		assertThrows(GroupAccessDeniedException.class, () -> albumService.listGroupAlbums(groupId, userId, false));
	}

	@Test
	void getAlbumByIdThrowsNotFoundWhenMissing() {
		UUID albumId = UUID.randomUUID();
		when(albumRepository.findById(albumId)).thenReturn(Optional.empty());

		assertThrows(ResourceNotFoundException.class, () -> albumService.getAlbumById(albumId, userId, false));
	}

	@Test
	void getAlbumByIdAllowsMemberForGroupMembersAlbum() {
		Album album = new Album();
		album.setId(UUID.randomUUID());
		album.setGroupId(groupId);
		album.setCreatedBy(UUID.randomUUID());
		album.setTitle("Shared");
		album.setVisibility(AlbumVisibility.GROUP_MEMBERS);

		when(albumRepository.findById(album.getId())).thenReturn(Optional.of(album));
		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(true);

		AlbumResponse response = albumService.getAlbumById(album.getId(), userId, false);
		assertEquals(album.getId(), response.id());
		assertEquals("Shared", response.title());
	}

	@Test
	void getAlbumByIdRejectsOtherMemberForPrivateAlbum() {
		Album album = new Album();
		album.setId(UUID.randomUUID());
		album.setGroupId(groupId);
		album.setCreatedBy(UUID.randomUUID());
		album.setTitle("Private");
		album.setVisibility(AlbumVisibility.PRIVATE);

		when(albumRepository.findById(album.getId())).thenReturn(Optional.of(album));
		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(true);

		assertThrows(GroupAccessDeniedException.class, () -> albumService.getAlbumById(album.getId(), userId, false));
	}

	@Test
	void updateAlbumUpdatesOnlyProvidedFieldsAndPreservesImmutableFields() {
		UUID albumId = UUID.randomUUID();
		Instant createdAt = Instant.parse("2026-12-17T08:00:00Z");
		Album existing = new Album();
		existing.setId(albumId);
		existing.setGroupId(groupId);
		existing.setCreatedBy(userId);
		existing.setTitle("Original");
		existing.setDescription("Original desc");
		existing.setVisibility(AlbumVisibility.GROUP_MEMBERS);
		existing.setCreatedAt(createdAt);
		existing.setUpdatedAt(createdAt);

		when(albumRepository.findById(albumId)).thenReturn(Optional.of(existing));
		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(true);
		when(albumRepository.saveAndFlush(any(Album.class))).thenAnswer(invocation -> invocation.getArgument(0));

		UpdateAlbumRequest request = new UpdateAlbumRequest();
		request.setTitle("  Updated  ");

		AlbumResponse response = albumService.updateAlbum(albumId, request, userId, false);

		assertEquals("Updated", response.title());
		assertEquals("Original desc", response.description());
		assertEquals(AlbumVisibility.GROUP_MEMBERS, response.visibility());
		assertEquals(userId, response.createdBy());
		assertEquals(groupId, response.groupId());
		assertEquals(createdAt, response.createdAt());
	}

	@Test
	void updateAlbumRejectsEmptyRequestWithoutHittingRepository() {
		UpdateAlbumRequest empty = new UpdateAlbumRequest();

		assertThrows(InvalidRequestException.class,
				() -> albumService.updateAlbum(UUID.randomUUID(), empty, userId, false));
		verify(albumRepository, never()).saveAndFlush(any());
	}

	@Test
	void deleteAlbumDeletesEmptyAlbumForCreator() {
		UUID albumId = UUID.randomUUID();
		Album album = new Album();
		album.setId(albumId);
		album.setGroupId(groupId);
		album.setCreatedBy(userId);
		album.setTitle("Empty Album");
		album.setVisibility(AlbumVisibility.GROUP_MEMBERS);

		when(albumRepository.findById(albumId)).thenReturn(Optional.of(album));
		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(true);
		when(mediaRepository.existsByAlbumId(albumId)).thenReturn(false);

		albumService.deleteAlbum(albumId, userId, false);

		verify(albumRepository).delete(album);
		verify(albumRepository).flush();
	}

	@Test
	void deleteAlbumThrowsConflictWhenAlbumContainsMedia() {
		UUID albumId = UUID.randomUUID();
		Album album = new Album();
		album.setId(albumId);
		album.setGroupId(groupId);
		album.setCreatedBy(userId);
		album.setTitle("Non-Empty Album");
		album.setVisibility(AlbumVisibility.GROUP_MEMBERS);

		when(albumRepository.findById(albumId)).thenReturn(Optional.of(album));
		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(true);
		when(mediaRepository.existsByAlbumId(albumId)).thenReturn(true);

		assertThrows(ResourceConflictException.class, () -> albumService.deleteAlbum(albumId, userId, false));
		verify(albumRepository, never()).delete(any());
	}
}
