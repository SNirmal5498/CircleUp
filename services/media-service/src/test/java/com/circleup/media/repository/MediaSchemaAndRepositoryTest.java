package com.circleup.media.repository;

import com.circleup.media.entity.Album;
import com.circleup.media.entity.AlbumVisibility;
import com.circleup.media.entity.Media;
import com.circleup.media.entity.MediaType;
import com.circleup.media.entity.UploadStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@ActiveProfiles("test")
class MediaSchemaAndRepositoryTest {

	@Autowired
	private AlbumRepository albumRepository;

	@Autowired
	private MediaRepository mediaRepository;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	private UUID groupId;
	private UUID otherGroupId;
	private UUID userId;

	@BeforeEach
	void setUp() {
		mediaRepository.deleteAll();
		albumRepository.deleteAll();
		groupId = UUID.randomUUID();
		otherGroupId = UUID.randomUUID();
		userId = UUID.randomUUID();
	}

	@Test
	void persistsAlbumAndQueriesByGroupIdOrderedDesc() {
		Album older = createAlbum(groupId, userId, "Trip Day 1", AlbumVisibility.GROUP_MEMBERS,
				Instant.parse("2026-12-17T08:00:00Z"));
		Album newer = createAlbum(groupId, userId, "Trip Day 2", AlbumVisibility.PRIVATE,
				Instant.parse("2026-12-17T09:00:00Z"));
		createAlbum(otherGroupId, userId, "Other Group Album", AlbumVisibility.GROUP_MEMBERS,
				Instant.parse("2026-12-17T10:00:00Z"));

		List<Album> albums = albumRepository.findByGroupIdOrderByCreatedAtDesc(groupId);
		assertEquals(2, albums.size());
		assertEquals(newer.getId(), albums.get(0).getId());
		assertEquals(older.getId(), albums.get(1).getId());

		assertTrue(albumRepository.findByIdAndGroupId(newer.getId(), groupId).isPresent());
		assertTrue(albumRepository.findByIdAndGroupId(newer.getId(), otherGroupId).isEmpty());
	}

	@Test
	void persistsMediaInAlbumAndQueriesRepositories() {
		Album album = createAlbum(groupId, userId, "Photos", AlbumVisibility.GROUP_MEMBERS,
				Instant.parse("2026-12-17T08:00:00Z"));

		Media first = createMedia(album, groupId, userId, MediaType.IMAGE, "groups/" + groupId + "/1.jpg",
				Instant.parse("2026-12-17T08:10:00Z"));
		Media second = createMedia(album, groupId, userId, MediaType.VIDEO, "groups/" + groupId + "/2.mp4",
				Instant.parse("2026-12-17T08:20:00Z"));

		List<Media> byGroup = mediaRepository.findByGroupIdOrderByCreatedAtDesc(groupId);
		assertEquals(2, byGroup.size());
		assertEquals(second.getId(), byGroup.get(0).getId());
		assertEquals(first.getId(), byGroup.get(1).getId());

		List<Media> byAlbum = mediaRepository.findByAlbumIdOrderByCreatedAtDesc(album.getId());
		assertEquals(2, byAlbum.size());
		assertEquals(second.getId(), byAlbum.get(0).getId());

		List<Media> byUploader = mediaRepository.findByUploadedByOrderByCreatedAtDesc(userId);
		assertEquals(2, byUploader.size());

		assertTrue(mediaRepository.findByIdAndGroupId(first.getId(), groupId).isPresent());
		assertTrue(mediaRepository.findByIdAndGroupId(first.getId(), otherGroupId).isEmpty());
	}

	@Test
	void allowsNullableAlbumAssociation() {
		Media standalone = createMedia(null, groupId, userId, MediaType.IMAGE,
				"groups/" + groupId + "/standalone.png", Instant.now());

		Media reloaded = mediaRepository.findById(standalone.getId()).orElseThrow();
		assertNotNull(reloaded.getId());
		assertNull(reloaded.getAlbum());
		assertEquals(groupId, reloaded.getGroupId());
	}

	@Test
	void rejectsMediaLinkedToAlbumInDifferentGroup() {
		Album otherGroupAlbum = createAlbum(otherGroupId, userId, "Other Group", AlbumVisibility.GROUP_MEMBERS,
				Instant.now());

		Media mismatched = new Media();
		mismatched.setAlbum(otherGroupAlbum);
		mismatched.setGroupId(groupId);
		mismatched.setUploadedBy(userId);
		mismatched.setMediaType(MediaType.IMAGE);
		mismatched.setOriginalFilename("photo.jpg");
		mismatched.setContentType("image/jpeg");
		mismatched.setFileSizeBytes(1024L);
		mismatched.setStorageBucket("circleup-media");
		mismatched.setStorageKey("groups/" + groupId + "/mismatch.jpg");
		mismatched.setUploadStatus(UploadStatus.PENDING);

		assertThrows(DataIntegrityViolationException.class, () -> mediaRepository.saveAndFlush(mismatched));
	}

	@Test
	void rejectsDuplicateStorageKey() {
		String sharedKey = "groups/" + groupId + "/duplicate.jpg";
		createMedia(null, groupId, userId, MediaType.IMAGE, sharedKey, Instant.now());

		Media duplicate = new Media();
		duplicate.setGroupId(groupId);
		duplicate.setUploadedBy(userId);
		duplicate.setMediaType(MediaType.IMAGE);
		duplicate.setOriginalFilename("duplicate.jpg");
		duplicate.setContentType("image/jpeg");
		duplicate.setFileSizeBytes(2048L);
		duplicate.setStorageBucket("circleup-media");
		duplicate.setStorageKey(sharedKey);
		duplicate.setUploadStatus(UploadStatus.READY);

		assertThrows(DataIntegrityViolationException.class, () -> mediaRepository.saveAndFlush(duplicate));
	}

	@Test
	void enforcesDatabaseCheckConstraintsOnEnumsAndFileSize() {
		assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update(
				"INSERT INTO media_service.albums (id, group_id, created_by, title, visibility) VALUES (?, ?, ?, ?, ?)",
				UUID.randomUUID(), groupId, userId, "Bad Visibility", "PUBLIC_WORLD"));

		assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update(
				"INSERT INTO media_service.media_items "
						+ "(id, group_id, uploaded_by, media_type, original_filename, content_type, file_size_bytes, storage_bucket, storage_key, upload_status) "
						+ "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
				UUID.randomUUID(), groupId, userId, "AUDIO", "clip.mp3", "audio/mpeg", 500L, "circleup-media",
				"groups/" + groupId + "/bad-type.mp3", "PENDING"));

		assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update(
				"INSERT INTO media_service.media_items "
						+ "(id, group_id, uploaded_by, media_type, original_filename, content_type, file_size_bytes, storage_bucket, storage_key, upload_status) "
						+ "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
				UUID.randomUUID(), groupId, userId, "IMAGE", "zero.jpg", "image/jpeg", 0L, "circleup-media",
				"groups/" + groupId + "/zero-size.jpg", "PENDING"));

		assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update(
				"INSERT INTO media_service.media_items "
						+ "(id, group_id, uploaded_by, media_type, original_filename, content_type, file_size_bytes, storage_bucket, storage_key, upload_status) "
						+ "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
				UUID.randomUUID(), groupId, userId, "IMAGE", "bad-status.jpg", "image/jpeg", 100L, "circleup-media",
				"groups/" + groupId + "/bad-status.jpg", "ARCHIVED"));
	}

	private Album createAlbum(
			UUID targetGroupId,
			UUID createdBy,
			String title,
			AlbumVisibility visibility,
			Instant createdAt
	) {
		Album album = new Album();
		album.setGroupId(targetGroupId);
		album.setCreatedBy(createdBy);
		album.setTitle(title);
		album.setVisibility(visibility);
		album.setCreatedAt(createdAt);
		album.setUpdatedAt(createdAt);
		return albumRepository.saveAndFlush(album);
	}

	private Media createMedia(
			Album album,
			UUID targetGroupId,
			UUID uploadedBy,
			MediaType mediaType,
			String storageKey,
			Instant createdAt
	) {
		Media media = new Media();
		media.setAlbum(album);
		media.setGroupId(targetGroupId);
		media.setUploadedBy(uploadedBy);
		media.setMediaType(mediaType);
		media.setOriginalFilename("sample-file");
		media.setContentType(mediaType == MediaType.IMAGE ? "image/jpeg" : "video/mp4");
		media.setFileSizeBytes(1024L);
		media.setStorageBucket("circleup-media");
		media.setStorageKey(storageKey);
		media.setUploadStatus(UploadStatus.READY);
		media.setCreatedAt(createdAt);
		media.setUpdatedAt(createdAt);
		return mediaRepository.saveAndFlush(media);
	}
}
