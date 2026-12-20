package com.circleup.media.service;

import com.circleup.media.client.GroupMembershipClient;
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
import com.circleup.media.entity.UploadStatus;
import com.circleup.media.repository.AlbumRepository;
import com.circleup.media.repository.MediaDownloadView;
import com.circleup.media.repository.MediaItemAccessView;
import com.circleup.media.repository.MediaRepository;
import com.circleup.media.security.ApiErrorResponse.ApiErrorDetail;
import com.circleup.media.storage.MediaStorageClient;
import com.circleup.media.storage.PresignedDownloadUrl;
import com.circleup.media.storage.PresignedUploadUrl;
import com.circleup.media.storage.StoredObjectMetadata;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Application service for media item queries and upload lifecycle operations.
 */
@Service
public class MediaService {

	public static final int MAX_PAGE_SIZE = 100;

	private final MediaRepository mediaRepository;
	private final AlbumRepository albumRepository;
	private final GroupMembershipClient groupMembershipClient;
	private final MediaStorageClient mediaStorageClient;
	private final MediaUploadValidator uploadValidator;
	private final MinioProperties minioProperties;
	private final TransactionTemplate transactionTemplate;

	@Autowired
	public MediaService(
			MediaRepository mediaRepository,
			AlbumRepository albumRepository,
			GroupMembershipClient groupMembershipClient,
			MediaStorageClient mediaStorageClient,
			MediaUploadValidator uploadValidator,
			MinioProperties minioProperties,
			PlatformTransactionManager transactionManager
	) {
		this(
				mediaRepository,
				albumRepository,
				groupMembershipClient,
				mediaStorageClient,
				uploadValidator,
				minioProperties,
				new TransactionTemplate(Objects.requireNonNull(transactionManager, "transactionManager must not be null"))
		);
	}

	public MediaService(
			MediaRepository mediaRepository,
			AlbumRepository albumRepository,
			GroupMembershipClient groupMembershipClient,
			MediaStorageClient mediaStorageClient,
			MediaUploadValidator uploadValidator,
			MinioProperties minioProperties
	) {
		this(
				mediaRepository,
				albumRepository,
				groupMembershipClient,
				mediaStorageClient,
				uploadValidator,
				minioProperties,
				(TransactionTemplate) null
		);
	}

	private MediaService(
			MediaRepository mediaRepository,
			AlbumRepository albumRepository,
			GroupMembershipClient groupMembershipClient,
			MediaStorageClient mediaStorageClient,
			MediaUploadValidator uploadValidator,
			MinioProperties minioProperties,
			TransactionTemplate transactionTemplate
	) {
		this.mediaRepository = mediaRepository;
		this.albumRepository = albumRepository;
		this.groupMembershipClient = groupMembershipClient;
		this.mediaStorageClient = mediaStorageClient;
		this.uploadValidator = uploadValidator;
		this.minioProperties = minioProperties;
		this.transactionTemplate = transactionTemplate;
	}

	/**
	 * Initiates a presigned upload by validating metadata/permissions, persisting a PENDING record,
	 * and generating a presigned PUT URL. Cleans up the PENDING record if URL generation fails.
	 */
	@Transactional
	public UploadUrlResponse initiateUpload(
			CreateUploadUrlRequest request,
			UUID authenticatedUserId,
			boolean isAdmin
	) {
		Objects.requireNonNull(request, "request must not be null");
		Objects.requireNonNull(authenticatedUserId, "authenticatedUserId must not be null");

		String normalizedContentType = uploadValidator.validateAndNormalize(
				request.mediaType(),
				request.contentType(),
				request.fileSizeBytes()
		);

		if (!groupMembershipClient.isGroupMember(request.groupId(), authenticatedUserId)) {
			throw new GroupAccessDeniedException("User is not a member of the requested group.");
		}

		Album targetAlbum = resolveAndAuthorizeAlbum(request.albumId(), request.groupId(), authenticatedUserId, isAdmin);
		String sanitizedFilename = sanitizeFilename(request.originalFilename());
		String storageKey = buildStorageKey(request.groupId(), sanitizedFilename);

		Media media = new Media();
		media.setAlbum(targetAlbum);
		media.setGroupId(request.groupId());
		media.setUploadedBy(authenticatedUserId);
		media.setMediaType(request.mediaType());
		media.setOriginalFilename(sanitizedFilename);
		media.setContentType(normalizedContentType);
		media.setFileSizeBytes(request.fileSizeBytes());
		media.setStorageBucket(minioProperties.getBucket());
		media.setStorageKey(storageKey);
		media.setUploadStatus(UploadStatus.PENDING);
		media.setCaption(request.caption());

		Media saved = mediaRepository.saveAndFlush(media);

		PresignedUploadUrl presigned;
		try {
			presigned = mediaStorageClient.generatePresignedPutUrl(
					storageKey,
					normalizedContentType,
					minioProperties.getPresignedUrlExpiry()
			);
		} catch (RuntimeException ex) {
			mediaRepository.delete(saved);
			mediaRepository.flush();
			throw ex;
		}

		return new UploadUrlResponse(
				saved.getId(),
				presigned.url(),
				Map.of("Content-Type", normalizedContentType),
				presigned.expiresAt(),
				saved.getUploadStatus()
		);
	}

	/**
	 * Completes a pending upload after verifying uploader identity, group membership,
	 * object existence in MinIO, and actual object metadata consistency.
	 */
	@Transactional
	public MediaItemResponse completeUpload(CompleteUploadRequest request, UUID authenticatedUserId) {
		Objects.requireNonNull(request, "request must not be null");
		Objects.requireNonNull(authenticatedUserId, "authenticatedUserId must not be null");

		Media media = mediaRepository.findByIdForUpdate(request.mediaId())
				.orElseThrow(() -> new ResourceNotFoundException("Media item not found."));

		if (!authenticatedUserId.equals(media.getUploadedBy())) {
			throw new GroupAccessDeniedException("Only the original uploader can complete this upload.");
		}

		if (!groupMembershipClient.isGroupMember(media.getGroupId(), authenticatedUserId)) {
			throw new GroupAccessDeniedException("User is not a member of the requested group.");
		}

		if (media.getUploadStatus() != UploadStatus.PENDING) {
			throw new ResourceConflictException(
					"Media upload cannot be completed from status " + media.getUploadStatus() + "."
			);
		}

		StoredObjectMetadata objectMetadata = mediaStorageClient.getObjectMetadata(media.getStorageKey())
				.orElseThrow(() -> new ResourceConflictException(
						"Uploaded object does not exist in storage."
				));

		verifyUploadedObjectMetadata(media, objectMetadata);

		media.setUploadStatus(UploadStatus.READY);
		Media saved = mediaRepository.saveAndFlush(media);
		return toMediaItemResponse(saved);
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

	/**
	 * Lists paginated READY media items belonging to an album after verifying membership and visibility.
	 */
	@Transactional(readOnly = true)
	public PageResponse<MediaItemResponse> listAlbumMedia(
			UUID albumId,
			UUID authenticatedUserId,
			boolean isAdmin,
			int page,
			int size
	) {
		Objects.requireNonNull(albumId, "albumId must not be null");
		Objects.requireNonNull(authenticatedUserId, "authenticatedUserId must not be null");

		validatePagination(page, size);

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

		Pageable pageable = PageRequest.of(page, size);
		return PageResponse.from(mediaRepository.findReadyMediaByAlbumId(albumId, pageable));
	}

	/**
	 * Retrieves a single media item by ID after verifying group membership and album visibility.
	 */
	@Transactional(readOnly = true)
	public MediaItemResponse getMediaItemById(UUID mediaId, UUID authenticatedUserId, boolean isAdmin) {
		Objects.requireNonNull(mediaId, "mediaId must not be null");
		Objects.requireNonNull(authenticatedUserId, "authenticatedUserId must not be null");

		MediaItemAccessView view = mediaRepository.findMediaItemAccessById(mediaId)
				.orElseThrow(() -> new ResourceNotFoundException("Media item not found."));

		MediaItemResponse item = view.item();

		if (!groupMembershipClient.isGroupMember(item.groupId(), authenticatedUserId)) {
			throw new GroupAccessDeniedException("User is not a member of the requested group.");
		}

		if (view.albumVisibility() == AlbumVisibility.PRIVATE
				&& !isAdmin
				&& !authenticatedUserId.equals(item.uploadedBy())
				&& !authenticatedUserId.equals(view.albumCreatedBy())) {
			throw new GroupAccessDeniedException("You do not have permission to view this private media item.");
		}

		return item;
	}

	/**
	 * Generates a temporary presigned download URL for a READY media item after verifying membership and visibility.
	 */
	public DownloadUrlResponse generateDownloadUrl(UUID mediaId, UUID authenticatedUserId, boolean isAdmin) {
		Objects.requireNonNull(mediaId, "mediaId must not be null");
		Objects.requireNonNull(authenticatedUserId, "authenticatedUserId must not be null");

		MediaDownloadView view = mediaRepository.findMediaDownloadViewById(mediaId)
				.orElseThrow(() -> new ResourceNotFoundException("Media item not found."));

		if (!groupMembershipClient.isGroupMember(view.groupId(), authenticatedUserId)) {
			throw new GroupAccessDeniedException("User is not a member of the requested group.");
		}

		if (view.albumVisibility() == AlbumVisibility.PRIVATE
				&& !isAdmin
				&& !authenticatedUserId.equals(view.uploadedBy())
				&& !authenticatedUserId.equals(view.albumCreatedBy())) {
			throw new GroupAccessDeniedException("You do not have permission to download this private media item.");
		}

		if (view.uploadStatus() != UploadStatus.READY) {
			throw new ResourceConflictException(
					"Media item is not ready for download (status: " + view.uploadStatus() + ")."
			);
		}

		PresignedDownloadUrl presigned = mediaStorageClient.generatePresignedGetUrl(
				view.storageKey(),
				minioProperties.getDownloadUrlExpiry()
		);
		return new DownloadUrlResponse(view.id(), presigned.url(), presigned.expiresAt());
	}

	/**
	 * Cancels a PENDING upload by fencing its status to FAILED in a short transaction,
	 * deleting any uploaded MinIO object outside the transaction, and removing the FAILED row.
	 * If MinIO deletion fails, the FAILED record is preserved for scheduled cleanup retry.
	 */
	public void cancelUpload(UUID mediaId, UUID authenticatedUserId, boolean isAdmin) {
		Objects.requireNonNull(mediaId, "mediaId must not be null");
		Objects.requireNonNull(authenticatedUserId, "authenticatedUserId must not be null");

		String storageKey = executeInTransaction(() -> {
			Media media = mediaRepository.findByIdForUpdate(mediaId)
					.orElseThrow(() -> new ResourceNotFoundException("Media item not found."));

			if (!groupMembershipClient.isGroupMember(media.getGroupId(), authenticatedUserId)) {
				throw new GroupAccessDeniedException("User is not a member of the requested group.");
			}

			if (!isAdmin && !authenticatedUserId.equals(media.getUploadedBy())) {
				throw new GroupAccessDeniedException("Only the original uploader or an administrator can cancel this upload.");
			}

			if (media.getUploadStatus() != UploadStatus.PENDING) {
				throw new ResourceConflictException(
						"Media upload cannot be cancelled from status " + media.getUploadStatus() + "."
				);
			}

			media.setUploadStatus(UploadStatus.FAILED);
			mediaRepository.saveAndFlush(media);
			return media.getStorageKey();
		});

		mediaStorageClient.deleteObject(storageKey);

		int deletedRows = mediaRepository.deleteFailedByMediaId(mediaId);
		if (deletedRows == 0) {
			throw new ResourceNotFoundException("Media item not found.");
		}
	}

	/**
	 * Deletes a media item by fencing it to FAILED in a short transaction (blocking concurrent completion
	 * or downloads), deleting the MinIO object outside any DB transaction, and removing the FAILED row.
	 */
	public void deleteMediaItem(UUID mediaId, UUID authenticatedUserId, boolean isAdmin) {
		Objects.requireNonNull(mediaId, "mediaId must not be null");
		Objects.requireNonNull(authenticatedUserId, "authenticatedUserId must not be null");

		String storageKey = executeInTransaction(() -> {
			Media media = mediaRepository.findByIdForUpdate(mediaId)
					.orElseThrow(() -> new ResourceNotFoundException("Media item not found."));

			if (!groupMembershipClient.isGroupMember(media.getGroupId(), authenticatedUserId)) {
				throw new GroupAccessDeniedException("User is not a member of the requested group.");
			}

			boolean isUploader = authenticatedUserId.equals(media.getUploadedBy());
			UUID albumCreator = media.getAlbum() != null ? media.getAlbum().getCreatedBy() : null;
			boolean isAlbumCreator = albumCreator != null && authenticatedUserId.equals(albumCreator);
			if (!isAdmin && !isUploader && !isAlbumCreator) {
				throw new GroupAccessDeniedException("You do not have permission to delete this media item.");
			}

			if (media.getUploadStatus() != UploadStatus.FAILED) {
				media.setUploadStatus(UploadStatus.FAILED);
				mediaRepository.saveAndFlush(media);
			}
			return media.getStorageKey();
		});

		// Delete object in MinIO outside any DB transaction so FAILED metadata stays intact for retry if storage fails.
		mediaStorageClient.deleteObject(storageKey);

		int deletedRows = mediaRepository.deleteFailedByMediaId(mediaId);
		if (deletedRows == 0) {
			throw new ResourceNotFoundException("Media item not found.");
		}
	}

	private <T> T executeInTransaction(java.util.function.Supplier<T> action) {
		if (transactionTemplate == null) {
			return action.get();
		}
		return transactionTemplate.execute(status -> action.get());
	}

	private Album resolveAndAuthorizeAlbum(UUID albumId, UUID groupId, UUID userId, boolean isAdmin) {
		if (albumId == null) {
			return null;
		}
		Album album = albumRepository.findById(albumId)
				.orElseThrow(() -> new ResourceNotFoundException("Album not found."));

		if (!groupId.equals(album.getGroupId())) {
			throw new InvalidRequestException(
					"Album does not belong to the requested group.",
					List.of(new ApiErrorDetail("albumId", "Album does not belong to the requested group"))
			);
		}

		if (album.getVisibility() == AlbumVisibility.PRIVATE
				&& !isAdmin
				&& !userId.equals(album.getCreatedBy())) {
			throw new GroupAccessDeniedException("You do not have permission to upload into this private album.");
		}

		return album;
	}

	private void verifyUploadedObjectMetadata(Media media, StoredObjectMetadata actual) {
		List<ApiErrorDetail> mismatches = new ArrayList<>();

		if (!Objects.equals(media.getFileSizeBytes(), actual.sizeBytes())) {
			mismatches.add(new ApiErrorDetail("fileSizeBytes",
					"Uploaded object size does not match initiated fileSizeBytes"));
		}

		String expectedType = uploadValidator.normalizeContentType(media.getContentType());
		String actualType = uploadValidator.normalizeContentType(actual.contentType());
		if (!expectedType.equals(actualType)) {
			mismatches.add(new ApiErrorDetail("contentType",
					"Uploaded object Content-Type does not match initiated contentType"));
		}

		if (!mismatches.isEmpty()) {
			throw new InvalidRequestException("Uploaded object metadata mismatch.", mismatches);
		}

		uploadValidator.validateAndNormalize(media.getMediaType(), actual.contentType(), actual.sizeBytes());
	}

	private String sanitizeFilename(String originalFilename) {
		String normalized = originalFilename.replace('\\', '/');
		int lastSlash = normalized.lastIndexOf('/');
		String baseName = lastSlash >= 0 ? normalized.substring(lastSlash + 1) : normalized;
		String cleaned = baseName.replaceAll("[^A-Za-z0-9._-]", "_");
		if (cleaned.isBlank() || ".".equals(cleaned) || "..".equals(cleaned)) {
			cleaned = "upload.bin";
		}
		return cleaned.length() > 255 ? cleaned.substring(0, 255) : cleaned;
	}

	private String buildStorageKey(UUID groupId, String sanitizedFilename) {
		return "groups/" + groupId + "/media/" + UUID.randomUUID() + "-" + sanitizedFilename;
	}

	private MediaItemResponse toMediaItemResponse(Media media) {
		UUID albumId = media.getAlbum() != null ? media.getAlbum().getId() : null;
		return new MediaItemResponse(
				media.getId(),
				albumId,
				media.getGroupId(),
				media.getUploadedBy(),
				media.getMediaType(),
				media.getOriginalFilename(),
				media.getContentType(),
				media.getFileSizeBytes(),
				media.getUploadStatus(),
				media.getCaption(),
				media.getCreatedAt()
		);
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
