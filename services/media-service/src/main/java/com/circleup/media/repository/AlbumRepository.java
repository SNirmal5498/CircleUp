package com.circleup.media.repository;

import com.circleup.media.entity.Album;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AlbumRepository extends JpaRepository<Album, UUID> {

	List<Album> findByGroupIdOrderByCreatedAtDesc(UUID groupId);

	@Query("""
			SELECT a FROM Album a
			WHERE a.groupId = :groupId
			  AND (a.visibility = com.circleup.media.entity.AlbumVisibility.GROUP_MEMBERS
			       OR a.createdBy = :userId)
			ORDER BY a.createdAt DESC
			""")
	List<Album> findVisibleAlbumsForMember(@Param("groupId") UUID groupId, @Param("userId") UUID userId);

	Optional<Album> findByIdAndGroupId(UUID id, UUID groupId);
}
