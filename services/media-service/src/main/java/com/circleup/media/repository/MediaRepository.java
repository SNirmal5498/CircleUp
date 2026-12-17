package com.circleup.media.repository;

import com.circleup.media.dto.MediaItemResponse;
import com.circleup.media.entity.Media;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MediaRepository extends JpaRepository<Media, UUID> {

	List<Media> findByGroupIdOrderByCreatedAtDesc(UUID groupId);

	List<Media> findByAlbumIdOrderByCreatedAtDesc(UUID albumId);

	List<Media> findByUploadedByOrderByCreatedAtDesc(UUID uploadedBy);

	Optional<Media> findByIdAndGroupId(UUID id, UUID groupId);

	boolean existsByAlbumId(UUID albumId);

	@Query(
			value = """
					SELECT new com.circleup.media.dto.MediaItemResponse(
						m.id, a.id, m.groupId, m.uploadedBy, m.mediaType,
						m.originalFilename, m.contentType, m.fileSizeBytes,
						m.uploadStatus, m.caption, m.createdAt
					)
					FROM Media m
					LEFT JOIN m.album a
					WHERE m.groupId = :groupId
					ORDER BY m.createdAt DESC
					""",
			countQuery = """
					SELECT COUNT(m)
					FROM Media m
					WHERE m.groupId = :groupId
					"""
	)
	Page<MediaItemResponse> findAllMediaByGroupId(@Param("groupId") UUID groupId, Pageable pageable);

	@Query(
			value = """
					SELECT new com.circleup.media.dto.MediaItemResponse(
						m.id, a.id, m.groupId, m.uploadedBy, m.mediaType,
						m.originalFilename, m.contentType, m.fileSizeBytes,
						m.uploadStatus, m.caption, m.createdAt
					)
					FROM Media m
					LEFT JOIN m.album a
					WHERE m.groupId = :groupId
					  AND (
					    a IS NULL
					    OR a.visibility = com.circleup.media.entity.AlbumVisibility.GROUP_MEMBERS
					    OR a.createdBy = :userId
					    OR m.uploadedBy = :userId
					  )
					ORDER BY m.createdAt DESC
					""",
			countQuery = """
					SELECT COUNT(m)
					FROM Media m
					LEFT JOIN m.album a
					WHERE m.groupId = :groupId
					  AND (
					    a IS NULL
					    OR a.visibility = com.circleup.media.entity.AlbumVisibility.GROUP_MEMBERS
					    OR a.createdBy = :userId
					    OR m.uploadedBy = :userId
					  )
					"""
	)
	Page<MediaItemResponse> findVisibleMediaForMember(
			@Param("groupId") UUID groupId,
			@Param("userId") UUID userId,
			Pageable pageable
	);

	@Query("""
			SELECT new com.circleup.media.repository.MediaItemAccessView(
				new com.circleup.media.dto.MediaItemResponse(
					m.id, a.id, m.groupId, m.uploadedBy, m.mediaType,
					m.originalFilename, m.contentType, m.fileSizeBytes,
					m.uploadStatus, m.caption, m.createdAt
				),
				a.visibility,
				a.createdBy
			)
			FROM Media m
			LEFT JOIN m.album a
			WHERE m.id = :mediaId
			""")
	Optional<MediaItemAccessView> findMediaItemAccessById(@Param("mediaId") UUID mediaId);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("SELECT m FROM Media m WHERE m.id = :mediaId")
	Optional<Media> findByIdForUpdate(@Param("mediaId") UUID mediaId);

	@Query("""
			SELECT new com.circleup.media.repository.MediaDeleteView(
				m.id, m.groupId, m.uploadedBy, a.createdBy, m.storageKey
			)
			FROM Media m
			LEFT JOIN m.album a
			WHERE m.id = :mediaId
			""")
	Optional<MediaDeleteView> findMediaDeleteViewById(@Param("mediaId") UUID mediaId);

	@Query("""
			SELECT new com.circleup.media.repository.MediaDownloadView(
				m.id, m.groupId, m.uploadedBy, a.visibility, a.createdBy, m.uploadStatus, m.storageKey
			)
			FROM Media m
			LEFT JOIN m.album a
			WHERE m.id = :mediaId
			""")
	Optional<MediaDownloadView> findMediaDownloadViewById(@Param("mediaId") UUID mediaId);

	@Modifying
	@Transactional
	@Query("DELETE FROM Media m WHERE m.id = :mediaId")
	int deleteByMediaId(@Param("mediaId") UUID mediaId);

	@Query(
			value = """
					SELECT new com.circleup.media.dto.MediaItemResponse(
						m.id, a.id, m.groupId, m.uploadedBy, m.mediaType,
						m.originalFilename, m.contentType, m.fileSizeBytes,
						m.uploadStatus, m.caption, m.createdAt
					)
					FROM Media m
					JOIN m.album a
					WHERE a.id = :albumId
					  AND m.uploadStatus = com.circleup.media.entity.UploadStatus.READY
					ORDER BY m.createdAt DESC
					""",
			countQuery = """
					SELECT COUNT(m)
					FROM Media m
					WHERE m.album.id = :albumId
					  AND m.uploadStatus = com.circleup.media.entity.UploadStatus.READY
					"""
	)
	Page<MediaItemResponse> findReadyMediaByAlbumId(@Param("albumId") UUID albumId, Pageable pageable);
}
