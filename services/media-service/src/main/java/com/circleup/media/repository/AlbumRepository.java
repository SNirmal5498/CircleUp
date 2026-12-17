package com.circleup.media.repository;

import com.circleup.media.entity.Album;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AlbumRepository extends JpaRepository<Album, UUID> {

	List<Album> findByGroupIdOrderByCreatedAtDesc(UUID groupId);

	Optional<Album> findByIdAndGroupId(UUID id, UUID groupId);
}
