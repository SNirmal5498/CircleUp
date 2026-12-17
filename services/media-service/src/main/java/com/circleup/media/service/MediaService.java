package com.circleup.media.service;

import com.circleup.media.client.GroupMembershipClient;
import com.circleup.media.dto.MediaItemResponse;
import com.circleup.media.dto.PagedResponse;
import com.circleup.media.repository.MediaRepository;
import com.circleup.media.security.ApiErrorResponse.ApiErrorDetail;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Application service for media item queries and operations.
 */
@Service
public class MediaService {

	public static final int MAX_PAGE_SIZE = 100;

	private final MediaRepository mediaRepository;
	private final GroupMembershipClient groupMembershipClient;

	public MediaService(MediaRepository mediaRepository, GroupMembershipClient groupMembershipClient) {
		this.mediaRepository = mediaRepository;
		this.groupMembershipClient = groupMembershipClient;
	}

	/**
	 * Lists paginated media items in a group, enforcing membership and album visibility rules in the database.
	 */
	@Transactional(readOnly = true)
	public PagedResponse<MediaItemResponse> listGroupMedia(
			UUID groupId,
			UUID authenticatedUserId,
			boolean isAdmin,
			int page,
			int size
	) {
		Objects.requireNonNull(groupId, "groupId must not be null");
		Objects.requireNonNull(authenticatedUserId, "authenticatedUserId must not be null");

		validatePagination(page, size);

		if (!groupMembershipClient.isGroupMember(groupId, authenticatedUserId)) {
			throw new GroupAccessDeniedException("User is not a member of the requested group.");
		}

		Pageable pageable = PageRequest.of(page, size);
		Page<MediaItemResponse> result = isAdmin
				? mediaRepository.findAllMediaByGroupId(groupId, pageable)
				: mediaRepository.findVisibleMediaForMember(groupId, authenticatedUserId, pageable);

		return PagedResponse.from(result);
	}

	private void validatePagination(int page, int size) {
		List<ApiErrorDetail> details = new ArrayList<>();
		if (page < 0) {
			details.add(new ApiErrorDetail("page", "page must be greater than or equal to 0"));
		}
		if (size < 1 || size > MAX_PAGE_SIZE) {
			details.add(new ApiErrorDetail("size", "size must be between 1 and " + MAX_PAGE_SIZE));
		}
		if (!details.isEmpty()) {
			throw new InvalidRequestException("Request validation failed.", details);
		}
	}
}
