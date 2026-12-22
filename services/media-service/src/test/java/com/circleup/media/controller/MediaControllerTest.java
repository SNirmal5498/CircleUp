package com.circleup.media.controller;

import com.circleup.media.client.GroupMembershipClient;
import com.circleup.media.client.GroupMembershipUnavailableException;
import com.circleup.media.config.JwtProperties;
import com.circleup.media.entity.Album;
import com.circleup.media.entity.AlbumVisibility;
import com.circleup.media.entity.Media;
import com.circleup.media.entity.UploadStatus;
import com.circleup.media.repository.AlbumRepository;
import com.circleup.media.repository.MediaRepository;
import com.circleup.media.storage.MediaStorageClient;
import com.circleup.media.storage.MediaStorageUnavailableException;
import com.circleup.media.storage.PresignedDownloadUrl;
import com.circleup.media.storage.PresignedUploadUrl;
import com.circleup.media.storage.StoredObjectMetadata;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
class MediaControllerTest {

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private JwtProperties jwtProperties;

	@Autowired
	private AlbumRepository albumRepository;

	@Autowired
	private MediaRepository mediaRepository;

	@MockitoBean
	private GroupMembershipClient groupMembershipClient;

	@MockitoBean
	private MediaStorageClient mediaStorageClient;

	@MockitoBean
	private com.circleup.media.security.AccessTokenVersionStore tokenVersionStore;

	private MockMvc mockMvc;
	private UUID groupId;
	private UUID userId;

	@BeforeEach
	void setUp() {
		org.mockito.Mockito.when(tokenVersionStore.validateTokenVersion(
				org.mockito.ArgumentMatchers.any(UUID.class),
				org.mockito.ArgumentMatchers.anyLong()))
				.thenReturn(com.circleup.media.security.AccessTokenVersionStore.ValidationStatus.VALID);
		mockMvc = MockMvcBuilders.webAppContextSetup(context)
				.apply(springSecurity())
				.build();
		mediaRepository.deleteAll();
		albumRepository.deleteAll();
		groupId = UUID.randomUUID();
		userId = UUID.randomUUID();
	}

	@Test
	void memberListsGroupMediaSuccessfullyWithoutExposingStorageDetails() throws Exception {
		UUID otherMember = UUID.randomUUID();
		Album sharedAlbum = saveAlbum(groupId, otherMember, "Shared", AlbumVisibility.GROUP_MEMBERS);

		Media ungrouped = saveMedia(null, groupId, otherMember, "standalone.jpg",
				Instant.parse("2026-12-17T08:00:00Z"));
		Media inSharedAlbum = saveMedia(sharedAlbum, groupId, otherMember, "album-photo.jpg",
				Instant.parse("2026-12-17T09:00:00Z"));

		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(true);
		String token = generateAccessToken(userId, List.of("ROLE_USER"));

		mockMvc.perform(get("/api/media/groups/{groupId}/items", groupId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items", hasSize(2)))
				.andExpect(jsonPath("$.page").value(0))
				.andExpect(jsonPath("$.size").value(20))
				.andExpect(jsonPath("$.totalItems").value(2))
				.andExpect(jsonPath("$.totalPages").value(1))
				.andExpect(jsonPath("$.items[0].id").value(inSharedAlbum.getId().toString()))
				.andExpect(jsonPath("$.items[0].albumId").value(sharedAlbum.getId().toString()))
				.andExpect(jsonPath("$.items[0].originalFilename").value("album-photo.jpg"))
				.andExpect(jsonPath("$.items[0].storageBucket").doesNotExist())
				.andExpect(jsonPath("$.items[0].storageKey").doesNotExist())
				.andExpect(jsonPath("$.items[1].id").value(ungrouped.getId().toString()))
				.andExpect(jsonPath("$.items[1].albumId").doesNotExist())
				.andExpect(jsonPath("$.items[1].storageBucket").doesNotExist())
				.andExpect(jsonPath("$.items[1].storageKey").doesNotExist());
	}

	@Test
	void emptyGroupReturnsEmptyPage() throws Exception {
		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(true);
		String token = generateAccessToken(userId, List.of("ROLE_USER"));

		mockMvc.perform(get("/api/media/groups/{groupId}/items", groupId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items", hasSize(0)))
				.andExpect(jsonPath("$.totalItems").value(0))
				.andExpect(jsonPath("$.totalPages").value(0));
	}

	@Test
	void paginationWorksAndFiltersPrivateAlbumMediaInDatabaseBeforePaging() throws Exception {
		UUID otherUser = UUID.randomUUID();
		Album privateAlbum = saveAlbum(groupId, otherUser, "Other Private", AlbumVisibility.PRIVATE);

		// 3 hidden private items (newest) + 3 visible ungrouped items (older)
		saveMedia(privateAlbum, groupId, otherUser, "private-1.jpg", Instant.parse("2026-12-17T12:00:00Z"));
		saveMedia(privateAlbum, groupId, otherUser, "private-2.jpg", Instant.parse("2026-12-17T11:50:00Z"));
		saveMedia(privateAlbum, groupId, otherUser, "private-3.jpg", Instant.parse("2026-12-17T11:40:00Z"));

		saveMedia(null, groupId, otherUser, "visible-1.jpg", Instant.parse("2026-12-17T10:00:00Z"));
		saveMedia(null, groupId, otherUser, "visible-2.jpg", Instant.parse("2026-12-17T09:00:00Z"));
		saveMedia(null, groupId, otherUser, "visible-3.jpg", Instant.parse("2026-12-17T08:00:00Z"));

		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(true);
		String token = generateAccessToken(userId, List.of("ROLE_USER"));

		// Page 0, size 2: must return 2 visible items (not empty due to hidden private items) and totalItems=3
		mockMvc.perform(get("/api/media/groups/{groupId}/items", groupId)
						.param("page", "0")
						.param("size", "2")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items", hasSize(2)))
				.andExpect(jsonPath("$.page").value(0))
				.andExpect(jsonPath("$.size").value(2))
				.andExpect(jsonPath("$.totalItems").value(3))
				.andExpect(jsonPath("$.totalPages").value(2))
				.andExpect(jsonPath("$.items[0].originalFilename").value("visible-1.jpg"))
				.andExpect(jsonPath("$.items[1].originalFilename").value("visible-2.jpg"));

		// Page 1, size 2: returns the 3rd visible item
		mockMvc.perform(get("/api/media/groups/{groupId}/items", groupId)
						.param("page", "1")
						.param("size", "2")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items", hasSize(1)))
				.andExpect(jsonPath("$.page").value(1))
				.andExpect(jsonPath("$.totalItems").value(3))
				.andExpect(jsonPath("$.items[0].originalFilename").value("visible-3.jpg"));
	}

	@Test
	void privateAlbumMediaVisibleToUploaderAndVerifiedRoleAdmin() throws Exception {
		UUID otherUser = UUID.randomUUID();
		Album otherPrivateAlbum = saveAlbum(groupId, otherUser, "Other Private", AlbumVisibility.PRIVATE);
		saveMedia(otherPrivateAlbum, groupId, otherUser, "other-private.jpg",
				Instant.parse("2026-12-17T08:00:00Z"));
		saveMedia(otherPrivateAlbum, groupId, userId, "my-upload-in-private.jpg",
				Instant.parse("2026-12-17T09:00:00Z"));

		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(true);

		// Ordinary member (userId) sees only their own upload, not otherUser's private item
		String userToken = generateAccessToken(userId, List.of("ROLE_USER"));
		mockMvc.perform(get("/api/media/groups/{groupId}/items", groupId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items", hasSize(1)))
				.andExpect(jsonPath("$.totalItems").value(1))
				.andExpect(jsonPath("$.items[0].originalFilename").value("my-upload-in-private.jpg"));

		// Verified ROLE_ADMIN sees all items in the group
		String adminToken = generateAccessToken(userId, List.of("ROLE_ADMIN"));
		mockMvc.perform(get("/api/media/groups/{groupId}/items", groupId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items", hasSize(2)))
				.andExpect(jsonPath("$.totalItems").value(2));
	}

	@Test
	void enforcesMaxPageSizeAndRejectsInvalidPaginationParametersWith400() throws Exception {
		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(true);
		String token = generateAccessToken(userId, List.of("ROLE_USER"));

		mockMvc.perform(get("/api/media/groups/{groupId}/items", groupId)
						.param("page", "0")
						.param("size", "100")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.size").value(100));

		mockMvc.perform(get("/api/media/groups/{groupId}/items", groupId)
						.param("page", "-1")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.status").value(400))
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
				.andExpect(jsonPath("$.details[0].field").value("page"));

		mockMvc.perform(get("/api/media/groups/{groupId}/items", groupId)
						.param("size", "0")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.status").value(400))
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
				.andExpect(jsonPath("$.details[0].field").value("size"));

		mockMvc.perform(get("/api/media/groups/{groupId}/items", groupId)
						.param("size", "101")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.status").value(400))
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
				.andExpect(jsonPath("$.details[0].field").value("size"));
	}

	@Test
	void handlesNonMember403MembershipUnavailable503AndUnauthenticated401() throws Exception {
		String token = generateAccessToken(userId, List.of("ROLE_USER"));

		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(false);
		mockMvc.perform(get("/api/media/groups/{groupId}/items", groupId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.status").value(403))
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));

		when(groupMembershipClient.isGroupMember(groupId, userId))
				.thenThrow(new GroupMembershipUnavailableException("Group Service unavailable"));
		mockMvc.perform(get("/api/media/groups/{groupId}/items", groupId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.status").value(503))
				.andExpect(jsonPath("$.code").value("GROUP_MEMBERSHIP_UNAVAILABLE"));

		mockMvc.perform(get("/api/media/groups/{groupId}/items", groupId))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.status").value(401))
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
	}

	@Test
	void getMediaItemByIdAllowsMemberForUngroupedAndGroupMembersAlbumWithoutStorageDetails() throws Exception {
		UUID otherMember = UUID.randomUUID();
		Album sharedAlbum = saveAlbum(groupId, otherMember, "Shared", AlbumVisibility.GROUP_MEMBERS);
		Media ungrouped = saveMedia(null, groupId, otherMember, "ungrouped.jpg", Instant.now());
		Media inShared = saveMedia(sharedAlbum, groupId, otherMember, "shared.jpg", Instant.now());

		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(true);
		String token = generateAccessToken(userId, List.of("ROLE_USER"));

		mockMvc.perform(get("/api/media/items/{mediaId}", ungrouped.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(ungrouped.getId().toString()))
				.andExpect(jsonPath("$.albumId").doesNotExist())
				.andExpect(jsonPath("$.originalFilename").value("ungrouped.jpg"))
				.andExpect(jsonPath("$.storageBucket").doesNotExist())
				.andExpect(jsonPath("$.storageKey").doesNotExist());

		mockMvc.perform(get("/api/media/items/{mediaId}", inShared.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(inShared.getId().toString()))
				.andExpect(jsonPath("$.albumId").value(sharedAlbum.getId().toString()))
				.andExpect(jsonPath("$.originalFilename").value("shared.jpg"))
				.andExpect(jsonPath("$.storageBucket").doesNotExist())
				.andExpect(jsonPath("$.storageKey").doesNotExist());
	}

	@Test
	void getMediaItemByIdEnforcesPrivateAlbumRulesForUploaderAlbumCreatorOrdinaryMemberAndRoleAdmin()
			throws Exception {
		UUID creatorId = UUID.randomUUID();
		UUID uploaderId = UUID.randomUUID();
		UUID ordinaryMemberId = UUID.randomUUID();

		Album privateAlbum = saveAlbum(groupId, creatorId, "Private Album", AlbumVisibility.PRIVATE);
		Media privateMedia = saveMedia(privateAlbum, groupId, uploaderId, "secret.jpg", Instant.now());

		// Uploader can retrieve
		when(groupMembershipClient.isGroupMember(groupId, uploaderId)).thenReturn(true);
		mockMvc.perform(get("/api/media/items/{mediaId}", privateMedia.getId())
						.header(HttpHeaders.AUTHORIZATION,
								"Bearer " + generateAccessToken(uploaderId, List.of("ROLE_USER"))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(privateMedia.getId().toString()));

		// Album creator can retrieve
		when(groupMembershipClient.isGroupMember(groupId, creatorId)).thenReturn(true);
		mockMvc.perform(get("/api/media/items/{mediaId}", privateMedia.getId())
						.header(HttpHeaders.AUTHORIZATION,
								"Bearer " + generateAccessToken(creatorId, List.of("ROLE_USER"))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(privateMedia.getId().toString()));

		// Ordinary member is denied (403)
		when(groupMembershipClient.isGroupMember(groupId, ordinaryMemberId)).thenReturn(true);
		mockMvc.perform(get("/api/media/items/{mediaId}", privateMedia.getId())
						.header(HttpHeaders.AUTHORIZATION,
								"Bearer " + generateAccessToken(ordinaryMemberId, List.of("ROLE_USER"))))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));

		// Verified ROLE_ADMIN can retrieve
		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(true);
		mockMvc.perform(get("/api/media/items/{mediaId}", privateMedia.getId())
						.header(HttpHeaders.AUTHORIZATION,
								"Bearer " + generateAccessToken(userId, List.of("ROLE_ADMIN"))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(privateMedia.getId().toString()));

		// Non-member ROLE_ADMIN is denied (403)
		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(false);
		mockMvc.perform(get("/api/media/items/{mediaId}", privateMedia.getId())
						.header(HttpHeaders.AUTHORIZATION,
								"Bearer " + generateAccessToken(userId, List.of("ROLE_ADMIN"))))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));
	}

	@Test
	void getMediaItemByIdHandlesNonMemberUnavailableUnknownInvalidUuidAndUnauthenticated() throws Exception {
		Media media = saveMedia(null, groupId, userId, "photo.jpg", Instant.now());
		String token = generateAccessToken(userId, List.of("ROLE_USER"));

		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(false);
		mockMvc.perform(get("/api/media/items/{mediaId}", media.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));

		when(groupMembershipClient.isGroupMember(groupId, userId))
				.thenThrow(new GroupMembershipUnavailableException("Group Service unavailable"));
		mockMvc.perform(get("/api/media/items/{mediaId}", media.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.code").value("GROUP_MEMBERSHIP_UNAVAILABLE"));

		mockMvc.perform(get("/api/media/items/{mediaId}", UUID.randomUUID())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));

		mockMvc.perform(get("/api/media/items/{mediaId}", "not-a-uuid")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_PARAMETER"));

		mockMvc.perform(get("/api/media/items/{mediaId}", media.getId()))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
	}

	@Test
	void getMediaItemRestEndpointWorksAlongsideItemsEndpoint() throws Exception {
		Media media = saveMedia(null, groupId, userId, "rest-photo.jpg", Instant.now());
		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(true);
		String token = generateAccessToken(userId, List.of("ROLE_USER"));

		mockMvc.perform(get("/api/media/{mediaId}", media.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(media.getId().toString()))
				.andExpect(jsonPath("$.originalFilename").value("rest-photo.jpg"))
				.andExpect(jsonPath("$.storageBucket").doesNotExist())
				.andExpect(jsonPath("$.storageKey").doesNotExist());
	}

	@Test
	void initiateUploadGeneratesPresignedUrlAndPendingRecordForValidImage() throws Exception {
		Album album = saveAlbum(groupId, userId, "Trip", AlbumVisibility.GROUP_MEMBERS);
		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(true);
		Instant expiresAt = Instant.parse("2026-12-17T16:00:00Z");
		when(mediaStorageClient.generatePresignedPutUrl(any(), eq("image/jpeg"), any()))
				.thenReturn(new PresignedUploadUrl("https://cdn.circleup.local/presigned-put",
						"circleup-media", "groups/" + groupId + "/media/file.jpg", expiresAt));

		String token = generateAccessToken(userId, List.of("ROLE_USER"));
		String body = """
				{
				  "groupId": "%s",
				  "albumId": "%s",
				  "originalFilename": "photo.jpg",
				  "contentType": "image/jpeg",
				  "fileSizeBytes": 204800,
				  "mediaType": "IMAGE",
				  "caption": "Sunset"
				}
				""".formatted(groupId, album.getId());

		mockMvc.perform(post("/api/media/upload-url")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(body))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.mediaId").isNotEmpty())
				.andExpect(jsonPath("$.uploadUrl").value("https://cdn.circleup.local/presigned-put"))
				.andExpect(jsonPath("$.requiredHeaders['Content-Type']").value("image/jpeg"))
				.andExpect(jsonPath("$.uploadStatus").value("PENDING"))
				.andExpect(jsonPath("$.storageBucket").doesNotExist())
				.andExpect(jsonPath("$.storageKey").doesNotExist());

		List<Media> persisted = mediaRepository.findByGroupIdOrderByCreatedAtDesc(groupId);
		assertEquals(1, persisted.size());
		assertEquals(UploadStatus.PENDING, persisted.get(0).getUploadStatus());
		assertEquals(userId, persisted.get(0).getUploadedBy());
	}

	@Test
	void initiateUploadValidatesMimeSizeVideoConfigAndMembership() throws Exception {
		String token = generateAccessToken(userId, List.of("ROLE_USER"));

		// Unsupported MIME type
		mockMvc.perform(post("/api/media/upload-url")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "groupId": "%s",
								  "originalFilename": "doc.pdf",
								  "contentType": "application/pdf",
								  "fileSizeBytes": 1024,
								  "mediaType": "IMAGE"
								}
								""".formatted(groupId)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

		// Image exceeding 10 MB default
		mockMvc.perform(post("/api/media/upload-url")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "groupId": "%s",
								  "originalFilename": "huge.jpg",
								  "contentType": "image/jpeg",
								  "fileSizeBytes": 10485761,
								  "mediaType": "IMAGE"
								}
								""".formatted(groupId)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

		// Non-positive file size
		mockMvc.perform(post("/api/media/upload-url")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "groupId": "%s",
								  "originalFilename": "empty.jpg",
								  "contentType": "image/jpeg",
								  "fileSizeBytes": 0,
								  "mediaType": "IMAGE"
								}
								""".formatted(groupId)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

		// Missing video configuration rejects VIDEO safely
		mockMvc.perform(post("/api/media/upload-url")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "groupId": "%s",
								  "originalFilename": "clip.mp4",
								  "contentType": "video/mp4",
								  "fileSizeBytes": 1024,
								  "mediaType": "VIDEO"
								}
								""".formatted(groupId)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

		// Non-member (403) and unavailable (503)
		String validImageBody = """
				{
				  "groupId": "%s",
				  "originalFilename": "photo.jpg",
				  "contentType": "image/jpeg",
				  "fileSizeBytes": 1024,
				  "mediaType": "IMAGE"
				}
				""".formatted(groupId);

		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(false);
		mockMvc.perform(post("/api/media/upload-url")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(validImageBody))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));

		when(groupMembershipClient.isGroupMember(groupId, userId))
				.thenThrow(new GroupMembershipUnavailableException("Group Service unavailable"));
		mockMvc.perform(post("/api/media/upload-url")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(validImageBody))
				.andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.code").value("GROUP_MEMBERSHIP_UNAVAILABLE"));
	}

	@Test
	void initiateUploadValidatesAlbumOwnershipAndCleansUpOnStorageFailure() throws Exception {
		UUID otherGroup = UUID.randomUUID();
		UUID otherUser = UUID.randomUUID();
		Album otherGroupAlbum = saveAlbum(otherGroup, userId, "Other Group", AlbumVisibility.GROUP_MEMBERS);
		Album privateAlbum = saveAlbum(groupId, otherUser, "Private", AlbumVisibility.PRIVATE);

		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(true);
		String token = generateAccessToken(userId, List.of("ROLE_USER"));

		// Unknown album (404)
		mockMvc.perform(post("/api/media/upload-url")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "groupId": "%s",
								  "albumId": "%s",
								  "originalFilename": "photo.jpg",
								  "contentType": "image/jpeg",
								  "fileSizeBytes": 1024,
								  "mediaType": "IMAGE"
								}
								""".formatted(groupId, UUID.randomUUID())))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));

		// Album belonging to another group (400)
		mockMvc.perform(post("/api/media/upload-url")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "groupId": "%s",
								  "albumId": "%s",
								  "originalFilename": "photo.jpg",
								  "contentType": "image/jpeg",
								  "fileSizeBytes": 1024,
								  "mediaType": "IMAGE"
								}
								""".formatted(groupId, otherGroupAlbum.getId())))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

		// Unauthorized private album upload (403)
		mockMvc.perform(post("/api/media/upload-url")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "groupId": "%s",
								  "albumId": "%s",
								  "originalFilename": "photo.jpg",
								  "contentType": "image/jpeg",
								  "fileSizeBytes": 1024,
								  "mediaType": "IMAGE"
								}
								""".formatted(groupId, privateAlbum.getId())))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));

		// Storage failure returns 503 and leaves no PENDING record
		when(mediaStorageClient.generatePresignedPutUrl(any(), any(), any()))
				.thenThrow(new MediaStorageUnavailableException("MinIO unavailable"));
		mockMvc.perform(post("/api/media/upload-url")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "groupId": "%s",
								  "originalFilename": "photo.jpg",
								  "contentType": "image/jpeg",
								  "fileSizeBytes": 1024,
								  "mediaType": "IMAGE"
								}
								""".formatted(groupId)))
				.andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.code").value("MEDIA_STORAGE_UNAVAILABLE"));

		assertTrue(mediaRepository.findByGroupIdOrderByCreatedAtDesc(groupId).isEmpty());
	}

	@Test
	void completeUploadTransitionsPendingToReadyAndRejectsRepeatedCompletion() throws Exception {
		Media pending = saveMediaWithStatus(null, groupId, userId, "photo.jpg",
				UploadStatus.PENDING, Instant.now());
		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(true);
		when(mediaStorageClient.getObjectMetadata(pending.getStorageKey()))
				.thenReturn(Optional.of(new StoredObjectMetadata("circleup-media",
						pending.getStorageKey(), 2048L, "image/jpeg")));

		String token = generateAccessToken(userId, List.of("ROLE_USER"));
		String body = """
				{ "mediaId": "%s" }
				""".formatted(pending.getId());

		mockMvc.perform(post("/api/media/complete")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(body))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(pending.getId().toString()))
				.andExpect(jsonPath("$.uploadStatus").value("READY"))
				.andExpect(jsonPath("$.storageBucket").doesNotExist())
				.andExpect(jsonPath("$.storageKey").doesNotExist());

		assertEquals(UploadStatus.READY, mediaRepository.findById(pending.getId()).orElseThrow().getUploadStatus());

		// Repeated completion returns 409
		mockMvc.perform(post("/api/media/complete")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(body))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("CONFLICT"));
	}

	@Test
	void completeUploadRejectsMissingObjectMismatchesWrongUserAndStorageFailuresWithoutMarkingReady()
			throws Exception {
		Media pending = saveMediaWithStatus(null, groupId, userId, "photo.jpg",
				UploadStatus.PENDING, Instant.now());
		String uploaderToken = generateAccessToken(userId, List.of("ROLE_USER"));
		String otherUserToken = generateAccessToken(UUID.randomUUID(), List.of("ROLE_USER"));
		String body = """
				{ "mediaId": "%s" }
				""".formatted(pending.getId());

		// Another user cannot complete (403)
		mockMvc.perform(post("/api/media/complete")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + otherUserToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(body))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));

		// Non-member cannot complete (403)
		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(false);
		mockMvc.perform(post("/api/media/complete")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + uploaderToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(body))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));

		// Membership unavailable (503)
		when(groupMembershipClient.isGroupMember(groupId, userId))
				.thenThrow(new GroupMembershipUnavailableException("Group Service unavailable"));
		mockMvc.perform(post("/api/media/complete")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + uploaderToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(body))
				.andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.code").value("GROUP_MEMBERSHIP_UNAVAILABLE"));

		doReturn(true).when(groupMembershipClient).isGroupMember(groupId, userId);
		when(mediaStorageClient.getObjectMetadata(pending.getStorageKey())).thenReturn(Optional.empty());
		mockMvc.perform(post("/api/media/complete")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + uploaderToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(body))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("CONFLICT"));

		// Size mismatch (400)
		when(mediaStorageClient.getObjectMetadata(pending.getStorageKey()))
				.thenReturn(Optional.of(new StoredObjectMetadata("circleup-media",
						pending.getStorageKey(), 9999L, "image/jpeg")));
		mockMvc.perform(post("/api/media/complete")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + uploaderToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(body))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

		// Content-Type mismatch (400)
		when(mediaStorageClient.getObjectMetadata(pending.getStorageKey()))
				.thenReturn(Optional.of(new StoredObjectMetadata("circleup-media",
						pending.getStorageKey(), 2048L, "image/png")));
		mockMvc.perform(post("/api/media/complete")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + uploaderToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(body))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

		// MinIO connection failure (503)
		when(mediaStorageClient.getObjectMetadata(pending.getStorageKey()))
				.thenThrow(new MediaStorageUnavailableException("MinIO unavailable"));
		mockMvc.perform(post("/api/media/complete")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + uploaderToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(body))
				.andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.code").value("MEDIA_STORAGE_UNAVAILABLE"));

		// Ensure failed verification never produces READY status
		assertEquals(UploadStatus.PENDING, mediaRepository.findById(pending.getId()).orElseThrow().getUploadStatus());
	}

	@Test
	void deleteMediaItemByUploaderDeletesMinioObjectAndDbRecordWithoutTouchingAlbumOrOtherMedia()
			throws Exception {
		Album album = saveAlbum(groupId, userId, "Trip", AlbumVisibility.GROUP_MEMBERS);
		Media target = saveMedia(album, groupId, userId, "target.jpg", Instant.now());
		Media sibling = saveMedia(album, groupId, userId, "sibling.jpg", Instant.now());

		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(true);
		String token = generateAccessToken(userId, List.of("ROLE_USER"));

		mockMvc.perform(delete("/api/media/{mediaId}", target.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isNoContent());

		verify(mediaStorageClient).deleteObject(target.getStorageKey());
		assertFalse(mediaRepository.findById(target.getId()).isPresent());
		assertTrue(mediaRepository.findById(sibling.getId()).isPresent());
		assertTrue(albumRepository.findById(album.getId()).isPresent());

		// Repeated deletion returns 404
		mockMvc.perform(delete("/api/media/{mediaId}", target.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
	}

	@Test
	void deleteMediaItemAllowsAlbumCreatorAndVerifiedRoleAdminAndDeniesUnauthorizedUsers() throws Exception {
		UUID creatorId = UUID.randomUUID();
		UUID uploaderId = UUID.randomUUID();
		UUID ordinaryMemberId = UUID.randomUUID();

		Album privateAlbum = saveAlbum(groupId, creatorId, "Private Album", AlbumVisibility.PRIVATE);
		Media item1 = saveMedia(privateAlbum, groupId, uploaderId, "one.jpg", Instant.now());
		Media item2 = saveMedia(privateAlbum, groupId, uploaderId, "two.jpg", Instant.now());

		// Ordinary member is denied (403)
		when(groupMembershipClient.isGroupMember(groupId, ordinaryMemberId)).thenReturn(true);
		mockMvc.perform(delete("/api/media/{mediaId}", item1.getId())
						.header(HttpHeaders.AUTHORIZATION,
								"Bearer " + generateAccessToken(ordinaryMemberId, List.of("ROLE_USER"))))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));
		verify(mediaStorageClient, never()).deleteObject(any());

		// Album creator can delete
		when(groupMembershipClient.isGroupMember(groupId, creatorId)).thenReturn(true);
		mockMvc.perform(delete("/api/media/{mediaId}", item1.getId())
						.header(HttpHeaders.AUTHORIZATION,
								"Bearer " + generateAccessToken(creatorId, List.of("ROLE_USER"))))
				.andExpect(status().isNoContent());
		verify(mediaStorageClient).deleteObject(item1.getStorageKey());
		assertFalse(mediaRepository.findById(item1.getId()).isPresent());

		// Non-member ROLE_ADMIN is denied (403)
		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(false);
		mockMvc.perform(delete("/api/media/{mediaId}", item2.getId())
						.header(HttpHeaders.AUTHORIZATION,
								"Bearer " + generateAccessToken(userId, List.of("ROLE_ADMIN"))))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));

		// Verified ROLE_ADMIN can delete
		doReturn(true).when(groupMembershipClient).isGroupMember(groupId, userId);
		mockMvc.perform(delete("/api/media/{mediaId}", item2.getId())
						.header(HttpHeaders.AUTHORIZATION,
								"Bearer " + generateAccessToken(userId, List.of("ROLE_ADMIN"))))
				.andExpect(status().isNoContent());
		verify(mediaStorageClient).deleteObject(item2.getStorageKey());
		assertFalse(mediaRepository.findById(item2.getId()).isPresent());
	}

	@Test
	void deleteMediaItemPreservesMetadataOnMinioFailureAndHandlesMissingNonMemberAndInvalidInputs()
			throws Exception {
		Media media = saveMedia(null, groupId, userId, "photo.jpg", Instant.now());
		String token = generateAccessToken(userId, List.of("ROLE_USER"));

		// Non-member (403)
		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(false);
		mockMvc.perform(delete("/api/media/{mediaId}", media.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));

		// Membership unavailable (503)
		when(groupMembershipClient.isGroupMember(groupId, userId))
				.thenThrow(new GroupMembershipUnavailableException("Group Service unavailable"));
		mockMvc.perform(delete("/api/media/{mediaId}", media.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.code").value("GROUP_MEMBERSHIP_UNAVAILABLE"));

		// MinIO connection failure returns 503 and preserves DB metadata for retry
		doReturn(true).when(groupMembershipClient).isGroupMember(groupId, userId);
		doThrow(new MediaStorageUnavailableException("MinIO connection failed"))
				.when(mediaStorageClient).deleteObject(media.getStorageKey());
		mockMvc.perform(delete("/api/media/{mediaId}", media.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.code").value("MEDIA_STORAGE_UNAVAILABLE"));
		assertTrue(mediaRepository.findById(media.getId()).isPresent());

		// Retry succeeds when MinIO recovers (or object was already missing)
		doNothing().when(mediaStorageClient).deleteObject(media.getStorageKey());
		mockMvc.perform(delete("/api/media/{mediaId}", media.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isNoContent());
		assertFalse(mediaRepository.findById(media.getId()).isPresent());

		// Unknown media ID (404), invalid UUID (400), unauthenticated (401)
		mockMvc.perform(delete("/api/media/{mediaId}", UUID.randomUUID())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));

		mockMvc.perform(delete("/api/media/{mediaId}", "not-a-uuid")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_PARAMETER"));

		mockMvc.perform(delete("/api/media/{mediaId}", UUID.randomUUID()))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
	}

	@Test
	void listAlbumMediaReturnsOnlyReadyItemsInRequestedAlbumWithPaginationAndNoStorageDetails() throws Exception {
		UUID otherMember = UUID.randomUUID();
		Album targetAlbum = saveAlbum(groupId, otherMember, "Trip Album", AlbumVisibility.GROUP_MEMBERS);
		Album otherAlbum = saveAlbum(groupId, otherMember, "Other Album", AlbumVisibility.GROUP_MEMBERS);

		// Excluded: PENDING, FAILED, and items in otherAlbum
		saveMediaWithStatus(targetAlbum, groupId, otherMember, "pending.jpg",
				UploadStatus.PENDING, Instant.parse("2026-12-17T12:00:00Z"));
		saveMediaWithStatus(targetAlbum, groupId, otherMember, "failed.jpg",
				UploadStatus.FAILED, Instant.parse("2026-12-17T11:50:00Z"));
		saveMediaWithStatus(otherAlbum, groupId, otherMember, "other-album.jpg",
				UploadStatus.READY, Instant.parse("2026-12-17T11:40:00Z"));

		// Included: 3 READY items in targetAlbum
		saveMediaWithStatus(targetAlbum, groupId, otherMember, "ready-1.jpg",
				UploadStatus.READY, Instant.parse("2026-12-17T10:00:00Z"));
		saveMediaWithStatus(targetAlbum, groupId, otherMember, "ready-2.jpg",
				UploadStatus.READY, Instant.parse("2026-12-17T09:00:00Z"));
		saveMediaWithStatus(targetAlbum, groupId, otherMember, "ready-3.jpg",
				UploadStatus.READY, Instant.parse("2026-12-17T08:00:00Z"));

		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(true);
		String token = generateAccessToken(userId, List.of("ROLE_USER"));

		// Page 0, size 2
		mockMvc.perform(get("/api/media/albums/{albumId}/items", targetAlbum.getId())
						.param("page", "0")
						.param("size", "2")
						.param("groupId", UUID.randomUUID().toString())
						.param("userId", otherMember.toString())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content", hasSize(2)))
				.andExpect(jsonPath("$.page").value(0))
				.andExpect(jsonPath("$.size").value(2))
				.andExpect(jsonPath("$.totalElements").value(3))
				.andExpect(jsonPath("$.totalPages").value(2))
				.andExpect(jsonPath("$.content[0].originalFilename").value("ready-1.jpg"))
				.andExpect(jsonPath("$.content[0].storageBucket").doesNotExist())
				.andExpect(jsonPath("$.content[0].storageKey").doesNotExist())
				.andExpect(jsonPath("$.content[1].originalFilename").value("ready-2.jpg"));

		// Page 1, size 2 (boundary)
		mockMvc.perform(get("/api/media/albums/{albumId}/items", targetAlbum.getId())
						.param("page", "1")
						.param("size", "2")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content", hasSize(1)))
				.andExpect(jsonPath("$.page").value(1))
				.andExpect(jsonPath("$.totalElements").value(3))
				.andExpect(jsonPath("$.content[0].originalFilename").value("ready-3.jpg"));

		// Out-of-range page 2, size 2
		mockMvc.perform(get("/api/media/albums/{albumId}/items", targetAlbum.getId())
						.param("page", "2")
						.param("size", "2")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content", hasSize(0)))
				.andExpect(jsonPath("$.totalElements").value(3))
				.andExpect(jsonPath("$.totalPages").value(2));
	}

	@Test
	void listAlbumMediaReturnsEmptyPageAndEnforcesPrivateAlbumRules() throws Exception {
		UUID creatorId = UUID.randomUUID();
		UUID otherMemberId = UUID.randomUUID();

		Album emptyAlbum = saveAlbum(groupId, creatorId, "Empty", AlbumVisibility.GROUP_MEMBERS);
		Album privateAlbum = saveAlbum(groupId, creatorId, "Private", AlbumVisibility.PRIVATE);
		saveMediaWithStatus(privateAlbum, groupId, creatorId, "secret.jpg", UploadStatus.READY, Instant.now());

		// Empty album
		when(groupMembershipClient.isGroupMember(groupId, otherMemberId)).thenReturn(true);
		mockMvc.perform(get("/api/media/albums/{albumId}/items", emptyAlbum.getId())
						.header(HttpHeaders.AUTHORIZATION,
								"Bearer " + generateAccessToken(otherMemberId, List.of("ROLE_USER"))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content", hasSize(0)))
				.andExpect(jsonPath("$.totalElements").value(0))
				.andExpect(jsonPath("$.totalPages").value(0));

		// Private album denied to ordinary member (403)
		mockMvc.perform(get("/api/media/albums/{albumId}/items", privateAlbum.getId())
						.header(HttpHeaders.AUTHORIZATION,
								"Bearer " + generateAccessToken(otherMemberId, List.of("ROLE_USER"))))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));

		// Private album allowed to creator (200)
		when(groupMembershipClient.isGroupMember(groupId, creatorId)).thenReturn(true);
		mockMvc.perform(get("/api/media/albums/{albumId}/items", privateAlbum.getId())
						.header(HttpHeaders.AUTHORIZATION,
								"Bearer " + generateAccessToken(creatorId, List.of("ROLE_USER"))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content", hasSize(1)))
				.andExpect(jsonPath("$.content[0].originalFilename").value("secret.jpg"));

		// Private album allowed to verified ROLE_ADMIN (200), denied to non-member ROLE_ADMIN (403)
		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(true);
		mockMvc.perform(get("/api/media/albums/{albumId}/items", privateAlbum.getId())
						.header(HttpHeaders.AUTHORIZATION,
								"Bearer " + generateAccessToken(userId, List.of("ROLE_ADMIN"))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content", hasSize(1)));

		doReturn(false).when(groupMembershipClient).isGroupMember(groupId, userId);
		mockMvc.perform(get("/api/media/albums/{albumId}/items", privateAlbum.getId())
						.header(HttpHeaders.AUTHORIZATION,
								"Bearer " + generateAccessToken(userId, List.of("ROLE_ADMIN"))))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));
	}

	@Test
	void listAlbumMediaHandlesNonMemberUnavailableMissingAlbumInvalidInputsAndUnauthenticated()
			throws Exception {
		Album album = saveAlbum(groupId, userId, "Trip", AlbumVisibility.GROUP_MEMBERS);
		String token = generateAccessToken(userId, List.of("ROLE_USER"));

		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(false);
		mockMvc.perform(get("/api/media/albums/{albumId}/items", album.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));

		when(groupMembershipClient.isGroupMember(groupId, userId))
				.thenThrow(new GroupMembershipUnavailableException("Group Service unavailable"));
		mockMvc.perform(get("/api/media/albums/{albumId}/items", album.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.code").value("GROUP_MEMBERSHIP_UNAVAILABLE"));

		mockMvc.perform(get("/api/media/albums/{albumId}/items", UUID.randomUUID())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));

		mockMvc.perform(get("/api/media/albums/{albumId}/items", "not-a-uuid")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_PARAMETER"));

		mockMvc.perform(get("/api/media/albums/{albumId}/items", album.getId())
						.param("page", "-1")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

		mockMvc.perform(get("/api/media/albums/{albumId}/items", album.getId())
						.param("size", "101")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

		mockMvc.perform(get("/api/media/albums/{albumId}/items", album.getId()))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
	}

	@Test
	void generateDownloadUrlReturnsPresignedUrlForReadyMediaWithoutStorageDetails() throws Exception {
		Media ready = saveMediaWithStatus(null, groupId, userId, "ready.jpg", UploadStatus.READY, Instant.now());
		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(true);
		Instant expiresAt = Instant.parse("2026-12-17T16:45:00Z");
		when(mediaStorageClient.generatePresignedGetUrl(eq(ready.getStorageKey()), eq(Duration.ofMinutes(15))))
				.thenReturn(new PresignedDownloadUrl(
						"https://cdn.circleup.local/circleup-media/download?X-Amz-Signature=xyz",
						expiresAt
				));

		String token = generateAccessToken(userId, List.of("ROLE_USER"));
		mockMvc.perform(get("/api/media/{mediaId}/download-url", ready.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.mediaId").value(ready.getId().toString()))
				.andExpect(jsonPath("$.downloadUrl")
						.value("https://cdn.circleup.local/circleup-media/download?X-Amz-Signature=xyz"))
				.andExpect(jsonPath("$.expiresAt").value(expiresAt.toString()))
				.andExpect(jsonPath("$.storageBucket").doesNotExist())
				.andExpect(jsonPath("$.storageKey").doesNotExist());
	}

	@Test
	void generateDownloadUrlEnforcesPrivateAlbumAndRoleAdminRules() throws Exception {
		UUID creatorId = UUID.randomUUID();
		UUID ordinaryMemberId = UUID.randomUUID();
		Album privateAlbum = saveAlbum(groupId, creatorId, "Private", AlbumVisibility.PRIVATE);
		Media privateMedia = saveMediaWithStatus(privateAlbum, groupId, creatorId, "secret.jpg",
				UploadStatus.READY, Instant.now());

		when(mediaStorageClient.generatePresignedGetUrl(eq(privateMedia.getStorageKey()), any()))
				.thenReturn(new PresignedDownloadUrl("https://cdn.circleup.local/secret",
						Instant.now().plus(Duration.ofMinutes(15))));

		// Unauthorized ordinary member -> 403
		when(groupMembershipClient.isGroupMember(groupId, ordinaryMemberId)).thenReturn(true);
		mockMvc.perform(get("/api/media/{mediaId}/download-url", privateMedia.getId())
						.header(HttpHeaders.AUTHORIZATION,
								"Bearer " + generateAccessToken(ordinaryMemberId, List.of("ROLE_USER"))))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));

		// Creator -> 200
		when(groupMembershipClient.isGroupMember(groupId, creatorId)).thenReturn(true);
		mockMvc.perform(get("/api/media/{mediaId}/download-url", privateMedia.getId())
						.header(HttpHeaders.AUTHORIZATION,
								"Bearer " + generateAccessToken(creatorId, List.of("ROLE_USER"))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.downloadUrl").value("https://cdn.circleup.local/secret"));

		// Verified ROLE_ADMIN -> 200
		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(true);
		mockMvc.perform(get("/api/media/{mediaId}/download-url", privateMedia.getId())
						.header(HttpHeaders.AUTHORIZATION,
								"Bearer " + generateAccessToken(userId, List.of("ROLE_ADMIN"))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.downloadUrl").value("https://cdn.circleup.local/secret"));

		// Non-member ROLE_ADMIN -> 403
		doReturn(false).when(groupMembershipClient).isGroupMember(groupId, userId);
		mockMvc.perform(get("/api/media/{mediaId}/download-url", privateMedia.getId())
						.header(HttpHeaders.AUTHORIZATION,
								"Bearer " + generateAccessToken(userId, List.of("ROLE_ADMIN"))))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));
	}

	@Test
	void generateDownloadUrlHandlesNonReadyStatesStorageFailureMembershipErrorsAndInvalidInputs()
			throws Exception {
		Media pending = saveMediaWithStatus(null, groupId, userId, "pending.jpg", UploadStatus.PENDING, Instant.now());
		Media failed = saveMediaWithStatus(null, groupId, userId, "failed.jpg", UploadStatus.FAILED, Instant.now());
		Media ready = saveMediaWithStatus(null, groupId, userId, "ready.jpg", UploadStatus.READY, Instant.now());
		String token = generateAccessToken(userId, List.of("ROLE_USER"));

		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(true);

		// PENDING -> 409
		mockMvc.perform(get("/api/media/{mediaId}/download-url", pending.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("CONFLICT"));

		// FAILED -> 409
		mockMvc.perform(get("/api/media/{mediaId}/download-url", failed.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("CONFLICT"));

		// MinIO unavailable -> 503
		when(mediaStorageClient.generatePresignedGetUrl(eq(ready.getStorageKey()), any()))
				.thenThrow(new MediaStorageUnavailableException("MinIO unavailable"));
		mockMvc.perform(get("/api/media/{mediaId}/download-url", ready.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.code").value("MEDIA_STORAGE_UNAVAILABLE"));

		// Non-member -> 403
		doReturn(false).when(groupMembershipClient).isGroupMember(groupId, userId);
		mockMvc.perform(get("/api/media/{mediaId}/download-url", ready.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));

		// Membership unavailable -> 503
		doThrow(new GroupMembershipUnavailableException("Group Service unavailable"))
				.when(groupMembershipClient).isGroupMember(groupId, userId);
		mockMvc.perform(get("/api/media/{mediaId}/download-url", ready.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.code").value("GROUP_MEMBERSHIP_UNAVAILABLE"));

		// Missing media (404), invalid UUID (400), unauthenticated (401)
		mockMvc.perform(get("/api/media/{mediaId}/download-url", UUID.randomUUID())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));

		mockMvc.perform(get("/api/media/{mediaId}/download-url", "not-a-uuid")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_PARAMETER"));

		mockMvc.perform(get("/api/media/{mediaId}/download-url", ready.getId()))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
	}

	private Media saveMediaWithStatus(
			Album album,
			UUID targetGroupId,
			UUID uploadedBy,
			String filename,
			UploadStatus status,
			Instant createdAt
	) {
		Media media = new Media();
		media.setAlbum(album);
		media.setGroupId(targetGroupId);
		media.setUploadedBy(uploadedBy);
		media.setMediaType(com.circleup.media.entity.MediaType.IMAGE);
		media.setOriginalFilename(filename);
		media.setContentType("image/jpeg");
		media.setFileSizeBytes(2048L);
		media.setStorageBucket("circleup-media");
		media.setStorageKey("groups/" + targetGroupId + "/" + UUID.randomUUID() + "-" + filename);
		media.setUploadStatus(status);
		media.setCaption("Caption for " + filename);
		media.setCreatedAt(createdAt);
		media.setUpdatedAt(createdAt);
		return mediaRepository.saveAndFlush(media);
	}

	private Album saveAlbum(UUID targetGroupId, UUID createdBy, String title, AlbumVisibility visibility) {
		Album album = new Album();
		album.setGroupId(targetGroupId);
		album.setCreatedBy(createdBy);
		album.setTitle(title);
		album.setVisibility(visibility);
		return albumRepository.saveAndFlush(album);
	}

	private Media saveMedia(
			Album album,
			UUID targetGroupId,
			UUID uploadedBy,
			String filename,
			Instant createdAt
	) {
		Media media = new Media();
		media.setAlbum(album);
		media.setGroupId(targetGroupId);
		media.setUploadedBy(uploadedBy);
		media.setMediaType(com.circleup.media.entity.MediaType.IMAGE);
		media.setOriginalFilename(filename);
		media.setContentType("image/jpeg");
		media.setFileSizeBytes(2048L);
		media.setStorageBucket("circleup-media");
		media.setStorageKey("groups/" + targetGroupId + "/" + UUID.randomUUID() + "-" + filename);
		media.setUploadStatus(UploadStatus.READY);
		media.setCaption("Caption for " + filename);
		media.setCreatedAt(createdAt);
		media.setUpdatedAt(createdAt);
		return mediaRepository.saveAndFlush(media);
	}

	@Test
	void cancelUploadReturns204ForUploaderAnd409ForReadyMedia() throws Exception {
		UUID groupId = UUID.randomUUID();
		UUID uploaderId = UUID.randomUUID();
		UUID otherMemberId = UUID.randomUUID();
		when(groupMembershipClient.isGroupMember(groupId, uploaderId)).thenReturn(true);
		when(groupMembershipClient.isGroupMember(groupId, otherMemberId)).thenReturn(true);

		Media pending = saveMedia(null, groupId, uploaderId, "pending.jpg", Instant.now());
		pending.setUploadStatus(UploadStatus.PENDING);
		mediaRepository.saveAndFlush(pending);

		Media ready = saveMedia(null, groupId, uploaderId, "ready.jpg", Instant.now());

		// Non-uploader cannot cancel
		mockMvc.perform(post("/api/media/{mediaId}/cancel", pending.getId())
						.header("Authorization", "Bearer " + generateAccessToken(otherMemberId, List.of("ROLE_USER"))))
				.andExpect(status().isForbidden());

		// READY upload cannot be cancelled
		mockMvc.perform(post("/api/media/{mediaId}/cancel", ready.getId())
						.header("Authorization", "Bearer " + generateAccessToken(uploaderId, List.of("ROLE_USER"))))
				.andExpect(status().isConflict());

		// Uploader cancels PENDING upload
		mockMvc.perform(post("/api/media/{mediaId}/cancel", pending.getId())
						.header("Authorization", "Bearer " + generateAccessToken(uploaderId, List.of("ROLE_USER"))))
				.andExpect(status().isNoContent());

		verify(mediaStorageClient).deleteObject(pending.getStorageKey());
	}

	private String generateAccessToken(UUID subject, List<String> roles) {
		Instant now = Instant.now();
		SecretKey key = Keys.hmacShaKeyFor(jwtProperties.getSecret().getBytes(StandardCharsets.UTF_8));
		return Jwts.builder()
				.id(UUID.randomUUID().toString())
				.issuer(jwtProperties.getIssuer())
				.subject(subject.toString())
				.claim("tokenType", "ACCESS")
				.claim("roles", roles)
				.claim("ver", 1L)
				.issuedAt(Date.from(now))
				.expiration(Date.from(now.plus(Duration.ofMinutes(15))))
				.signWith(key, Jwts.SIG.HS256)
				.compact();
	}
}
