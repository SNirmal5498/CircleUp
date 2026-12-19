package com.circleup.media.service;

import com.circleup.media.client.GroupMembershipClient;
import com.circleup.media.dto.AlbumResponse;
import com.circleup.media.dto.CreateAlbumRequest;
import com.circleup.media.dto.UpdateAlbumRequest;
import com.circleup.media.entity.Album;
import com.circleup.media.entity.AlbumVisibility;
import com.circleup.media.repository.AlbumRepository;
import com.circleup.media.repository.MediaRepository;
import com.circleup.media.security.ApiErrorResponse.ApiErrorDetail;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Application service for album operations.
 */
@Service
public class AlbumService {

	private final AlbumRepository albumRepository;
	private final MediaRepository mediaRepository;
	private final GroupMembershipClient groupMembershipClient;

	public AlbumService(
			AlbumRepository albumRepository,
			MediaRepository mediaRepository,
			GroupMembershipClient groupMembershipClient
	) {
		this.albumRepository = albumRepository;
		this.mediaRepository = mediaRepository;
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

	/**
	 * Partially updates an existing album's title, description, or visibility.
	 */
	@Transactional
	public AlbumResponse updateAlbum(
			UUID albumId,
			UpdateAlbumRequest request,
			UUID authenticatedUserId,
			boolean isAdmin
	) {
		Objects.requireNonNull(albumId, "albumId must not be null");
		Objects.requireNonNull(request, "request must not be null");
		Objects.requireNonNull(authenticatedUserId, "authenticatedUserId must not be null");

		validateUpdateRequest(request);

		Album album = albumRepository.findById(albumId)
				.orElseThrow(() -> new ResourceNotFoundException("Album not found."));

		if (!groupMembershipClient.isGroupMember(album.getGroupId(), authenticatedUserId)) {
			throw new GroupAccessDeniedException("User is not a member of the requested group.");
		}

		// Group admin/owner verification is pending Group Service contract confirmation.
		if (!isAdmin && !authenticatedUserId.equals(album.getCreatedBy())) {
			throw new GroupAccessDeniedException("You do not have permission to update this album.");
		}

		if (request.isTitleProvided()) {
			album.setTitle(request.getTitle().trim());
		}
		if (request.isDescriptionProvided()) {
			album.setDescription(request.getDescription());
		}
		if (request.isVisibilityProvided()) {
			album.setVisibility(request.getVisibility());
		}

		Album saved = albumRepository.saveAndFlush(album);
		return AlbumResponse.from(saved);
	}

	/**
	 * Deletes an empty album after verifying group membership and ownership/admin permissions.
	 */
	@Transactional
	public void deleteAlbum(UUID albumId, UUID authenticatedUserId, boolean isAdmin) {
		Objects.requireNonNull(albumId, "albumId must not be null");
		Objects.requireNonNull(authenticatedUserId, "authenticatedUserId must not be null");

		Album album = albumRepository.findById(albumId)
				.orElseThrow(() -> new ResourceNotFoundException("Album not found."));

		if (!groupMembershipClient.isGroupMember(album.getGroupId(), authenticatedUserId)) {
			throw new GroupAccessDeniedException("User is not a member of the requested group.");
		}

		// Group admin/owner verification is pending Group Service contract confirmation.
		if (!isAdmin && !authenticatedUserId.equals(album.getCreatedBy())) {
			throw new GroupAccessDeniedException("You do not have permission to delete this album.");
		}

		if (mediaRepository.existsByAlbumId(albumId)) {
			throw new ResourceConflictException("Album cannot be deleted while it still contains media items.");
		}

		albumRepository.delete(album);
		albumRepository.flush();
	}

	private void validateUpdateRequest(UpdateAlbumRequest request) {
		List<ApiErrorDetail> details = new ArrayList<>();

		for (String unknownField : request.getUnknownFields()) {
			details.add(new ApiErrorDetail(unknownField, "Field is not allowed."));
		}

		if (details.isEmpty() && !request.hasAnySupportedField()) {
			details.add(new ApiErrorDetail("request", "At least one updatable field must be supplied."));
		}

		if (request.isTitleProvided()) {
			String title = request.getTitle();
			if (title == null || title.isBlank()) {
				details.add(new ApiErrorDetail("title", "title must not be blank"));
			} else if (title.length() > 150) {
				details.add(new ApiErrorDetail("title", "title must not exceed 150 characters"));
			}
		}

		if (request.isDescriptionProvided() && request.getDescription() != null
				&& request.getDescription().length() > 1000) {
			details.add(new ApiErrorDetail("description", "description must not exceed 1000 characters"));
		}

		if (request.isVisibilityProvided() && request.getVisibility() == null) {
			details.add(new ApiErrorDetail("visibility", "visibility must not be null"));
		}

		if (!details.isEmpty()) {
			throw new InvalidRequestException("Request validation failed.", details);
		}
	}
}
