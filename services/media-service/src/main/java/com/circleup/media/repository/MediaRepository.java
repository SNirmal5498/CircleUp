package com.circleup.media.repository;

import com.circleup.media.entity.Media;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MediaRepository extends JpaRepository<Media, UUID> {

	List<Media> findByGroupIdOrderByCreatedAtDesc(UUID groupId);

	List<Media> findByAlbumIdOrderByCreatedAtDesc(UUID albumId);

	List<Media> findByUploadedByOrderByCreatedAtDesc(UUID uploadedBy);

	Optional<Media> findByIdAndGroupId(UUID id, UUID groupId);

	boolean existsByAlbumId(UUID albumId);
}
