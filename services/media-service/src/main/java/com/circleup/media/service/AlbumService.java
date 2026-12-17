package com.circleup.media.service;

import com.circleup.media.client.GroupMembershipClient;
import com.circleup.media.dto.AlbumResponse;
import com.circleup.media.dto.CreateAlbumRequest;
import com.circleup.media.entity.Album;
import com.circleup.media.entity.AlbumVisibility;
import com.circleup.media.repository.AlbumRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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
}
