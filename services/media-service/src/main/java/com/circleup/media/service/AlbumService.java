package com.circleup.media.service;

import com.circleup.media.client.GroupMembershipClient;
import com.circleup.media.dto.AlbumResponse;
import com.circleup.media.dto.CreateAlbumRequest;
import com.circleup.media.entity.Album;
import com.circleup.media.entity.AlbumVisibility;
import com.circleup.media.repository.AlbumRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Application service for album operations.
 */
@Service
public class AlbumService {

	private final AlbumRepository albumRepository;
	private final GroupMembershipClient groupMembershipClient;

	public AlbumService(AlbumRepository albumRepository, GroupMembershipClient groupMembershipClient) {
		this.albumRepository = albumRepository;
		this.groupMembershipClient = groupMembershipClient;
	}

	/**
	 * Creates a new album in the target group for an authenticated group member.
	 */
	@Transactional
	public AlbumResponse createAlbum(CreateAlbumRequest request, UUID authenticatedUserId) {
		Objects.requireNonNull(request, "request must not be null");
		Objects.requireNonNull(authenticatedUserId, "authenticatedUserId must not be null");

		if (!groupMembershipClient.isGroupMember(request.groupId(), authenticatedUserId)) {
			throw new GroupAccessDeniedException("User is not a member of the requested group.");
		}

		Album album = new Album();
		album.setGroupId(request.groupId());
		album.setCreatedBy(authenticatedUserId);
		album.setTitle(request.title().trim());
		album.setDescription(request.description());
		album.setVisibility(request.visibility() != null ? request.visibility() : AlbumVisibility.GROUP_MEMBERS);

		Album saved = albumRepository.save(album);
		return AlbumResponse.from(saved);
	}

	/**
	 * Lists visible albums in the requested group for an authenticated group member.
	 */
	@Transactional(readOnly = true)
	public List<AlbumResponse> listGroupAlbums(UUID groupId, UUID authenticatedUserId, boolean isAdmin) {
		Objects.requireNonNull(groupId, "groupId must not be null");
		Objects.requireNonNull(authenticatedUserId, "authenticatedUserId must not be null");

		if (!groupMembershipClient.isGroupMember(groupId, authenticatedUserId)) {
			throw new GroupAccessDeniedException("User is not a member of the requested group.");
		}

		List<Album> albums = isAdmin
				? albumRepository.findByGroupIdOrderByCreatedAtDesc(groupId)
				: albumRepository.findVisibleAlbumsForMember(groupId, authenticatedUserId);

		return albums.stream()
				.map(AlbumResponse::from)
				.toList();
	}

	/**
	 * Retrieves a single album by ID after verifying group membership and visibility rules.
	 */
	@Transactional(readOnly = true)
	public AlbumResponse getAlbumById(UUID albumId, UUID authenticatedUserId, boolean isAdmin) {
		Objects.requireNonNull(albumId, "albumId must not be null");
		Objects.requireNonNull(authenticatedUserId, "authenticatedUserId must not be null");

		Album album = albumRepository.findById(albumId)
				.orElseThrow(() -> new ResourceNotFoundException("Album not found."));

		if (!groupMembershipClient.isGroupMember(album.getGroupId(), authenticatedUserId)) {
			throw new GroupAccessDeniedException("User is not a member of the requested group.");
		}

		if (album.getVisibility() == AlbumVisibility.PRIVATE
				&& !isAdmin
				&& !authenticatedUserId.equals(album.getCreatedBy())) {
			throw new GroupAccessDeniedException("You do not have permission to view this private album.");
		}

		return AlbumResponse.from(album);
	}
}
