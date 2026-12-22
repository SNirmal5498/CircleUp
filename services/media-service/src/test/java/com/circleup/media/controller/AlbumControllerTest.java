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
import java.util.UUID;

import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
class AlbumControllerTest {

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
	void createsAlbumForAuthorizedMemberWithDefaultVisibilityAndAuthenticatedCreatedBy() throws Exception {
		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(true);
		String token = generateAccessToken(userId, List.of("ROLE_USER"));

		String body = """
				{
				  "groupId": "%s",
				  "title": "College Trip",
				  "description": "Photos from our college trip"
				}
				""".formatted(groupId);

		mockMvc.perform(post("/api/media/albums")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(body))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.id").isNotEmpty())
				.andExpect(jsonPath("$.groupId").value(groupId.toString()))
				.andExpect(jsonPath("$.createdBy").value(userId.toString()))
				.andExpect(jsonPath("$.title").value("College Trip"))
				.andExpect(jsonPath("$.description").value("Photos from our college trip"))
				.andExpect(jsonPath("$.visibility").value("GROUP_MEMBERS"))
				.andExpect(jsonPath("$.createdAt").isNotEmpty())
				.andExpect(jsonPath("$.updatedAt").isNotEmpty());

		List<Album> saved = albumRepository.findByGroupIdOrderByCreatedAtDesc(groupId);
		assertEquals(1, saved.size());
		assertEquals(userId, saved.get(0).getCreatedBy());
		assertEquals(AlbumVisibility.GROUP_MEMBERS, saved.get(0).getVisibility());
	}

	@Test
	void createsAlbumWithExplicitPrivateVisibility() throws Exception {
		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(true);
		String token = generateAccessToken(userId, List.of("ROLE_USER"));

		String body = """
				{
				  "groupId": "%s",
				  "title": "Private Notes",
				  "visibility": "PRIVATE"
				}
				""".formatted(groupId);

		mockMvc.perform(post("/api/media/albums")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(body))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.visibility").value("PRIVATE"));
	}

	@Test
	void rejectsMissingGroupId() throws Exception {
		String token = generateAccessToken(userId, List.of("ROLE_USER"));

		String body = """
				{
				  "title": "College Trip"
				}
				""";

		mockMvc.perform(post("/api/media/albums")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(body))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.status").value(400))
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
				.andExpect(jsonPath("$.details[0].field").value("groupId"));
	}

	@Test
	void rejectsBlankTitle() throws Exception {
		String token = generateAccessToken(userId, List.of("ROLE_USER"));

		String body = """
				{
				  "groupId": "%s",
				  "title": "   "
				}
				""".formatted(groupId);

		mockMvc.perform(post("/api/media/albums")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(body))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.status").value(400))
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
				.andExpect(jsonPath("$.details[0].field").value("title"));
	}

	@Test
	void rejectsTitleExceeding150Characters() throws Exception {
		String token = generateAccessToken(userId, List.of("ROLE_USER"));
		String longTitle = "a".repeat(151);

		String body = """
				{
				  "groupId": "%s",
				  "title": "%s"
				}
				""".formatted(groupId, longTitle);

		mockMvc.perform(post("/api/media/albums")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(body))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.status").value(400))
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
				.andExpect(jsonPath("$.details[0].field").value("title"));
	}

	@Test
	void rejectsDescriptionExceeding1000Characters() throws Exception {
		String token = generateAccessToken(userId, List.of("ROLE_USER"));
		String longDescription = "b".repeat(1001);

		String body = """
				{
				  "groupId": "%s",
				  "title": "College Trip",
				  "description": "%s"
				}
				""".formatted(groupId, longDescription);

		mockMvc.perform(post("/api/media/albums")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(body))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.status").value(400))
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
				.andExpect(jsonPath("$.details[0].field").value("description"));
	}

	@Test
	void rejectsInvalidVisibility() throws Exception {
		String token = generateAccessToken(userId, List.of("ROLE_USER"));

		String body = """
				{
				  "groupId": "%s",
				  "title": "College Trip",
				  "visibility": "PUBLIC_WORLD"
				}
				""".formatted(groupId);

		mockMvc.perform(post("/api/media/albums")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(body))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.status").value(400))
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST_BODY"));
	}

	@Test
	void rejectsNonMemberWithForbidden403() throws Exception {
		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(false);
		String token = generateAccessToken(userId, List.of("ROLE_USER"));

		String body = """
				{
				  "groupId": "%s",
				  "title": "College Trip"
				}
				""".formatted(groupId);

		mockMvc.perform(post("/api/media/albums")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(body))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.status").value(403))
				.andExpect(jsonPath("$.code").value("FORBIDDEN"))
				.andExpect(jsonPath("$.path").value("/api/media/albums"));
	}

	@Test
	void returns503WhenMembershipVerificationIsUnavailable() throws Exception {
		when(groupMembershipClient.isGroupMember(groupId, userId))
				.thenThrow(new GroupMembershipUnavailableException("Group membership verification is unavailable."));
		String token = generateAccessToken(userId, List.of("ROLE_USER"));

		String body = """
				{
				  "groupId": "%s",
				  "title": "College Trip"
				}
				""".formatted(groupId);

		mockMvc.perform(post("/api/media/albums")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(body))
				.andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.status").value(503))
				.andExpect(jsonPath("$.code").value("GROUP_MEMBERSHIP_UNAVAILABLE"))
				.andExpect(jsonPath("$.path").value("/api/media/albums"));
	}

	@Test
	void rejectsMissingAuthenticationWith401() throws Exception {
		String body = """
				{
				  "groupId": "%s",
				  "title": "College Trip"
				}
				""".formatted(groupId);

		mockMvc.perform(post("/api/media/albums")
						.contentType(MediaType.APPLICATION_JSON)
						.content(body))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.status").value(401))
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
	}

	@Test
	void listGroupAlbumsReturnsGroupMembersAndOwnPrivateAlbumsOnly() throws Exception {
		UUID otherMemberId = UUID.randomUUID();
		UUID otherGroupId = UUID.randomUUID();

		saveAlbum(groupId, otherMemberId, "Shared Album", AlbumVisibility.GROUP_MEMBERS,
				Instant.parse("2026-12-17T08:00:00Z"));
		saveAlbum(groupId, userId, "My Private Album", AlbumVisibility.PRIVATE,
				Instant.parse("2026-12-17T09:00:00Z"));
		saveAlbum(groupId, otherMemberId, "Other Private Album", AlbumVisibility.PRIVATE,
				Instant.parse("2026-12-17T10:00:00Z"));
		saveAlbum(otherGroupId, userId, "Different Group Album", AlbumVisibility.GROUP_MEMBERS,
				Instant.parse("2026-12-17T11:00:00Z"));

		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(true);
		String token = generateAccessToken(userId, List.of("ROLE_USER"));

		// Also verify query param userId cannot override authenticated SecurityContext userId
		mockMvc.perform(get("/api/media/groups/{groupId}/albums", groupId)
						.param("userId", otherMemberId.toString())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$", hasSize(2)))
				.andExpect(jsonPath("$[0].title").value("My Private Album"))
				.andExpect(jsonPath("$[1].title").value("Shared Album"));
	}

	@Test
	void listGroupAlbumsAllowsRoleAdminToSeePrivateAlbumsInGroup() throws Exception {
		UUID creatorId = UUID.randomUUID();
		saveAlbum(groupId, creatorId, "Creator Private Album", AlbumVisibility.PRIVATE, Instant.now());

		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(true);
		String adminToken = generateAccessToken(userId, List.of("ROLE_ADMIN"));

		mockMvc.perform(get("/api/media/groups/{groupId}/albums", groupId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$", hasSize(1)))
				.andExpect(jsonPath("$[0].title").value("Creator Private Album"))
				.andExpect(jsonPath("$[0].visibility").value("PRIVATE"));
	}

	@Test
	void listGroupAlbumsReturnsEmptyListWhenNoVisibleAlbumsExist() throws Exception {
		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(true);
		String token = generateAccessToken(userId, List.of("ROLE_USER"));

		mockMvc.perform(get("/api/media/groups/{groupId}/albums", groupId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$", hasSize(0)));
	}

	@Test
	void listGroupAlbumsRejectsNonMemberWith403() throws Exception {
		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(false);
		String token = generateAccessToken(userId, List.of("ROLE_USER"));

		mockMvc.perform(get("/api/media/groups/{groupId}/albums", groupId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.status").value(403))
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));
	}

	@Test
	void listGroupAlbumsReturns503WhenMembershipServiceUnavailable() throws Exception {
		when(groupMembershipClient.isGroupMember(groupId, userId))
				.thenThrow(new GroupMembershipUnavailableException("Group Service unavailable"));
		String token = generateAccessToken(userId, List.of("ROLE_USER"));

		mockMvc.perform(get("/api/media/groups/{groupId}/albums", groupId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.status").value(503))
				.andExpect(jsonPath("$.code").value("GROUP_MEMBERSHIP_UNAVAILABLE"));
	}

	@Test
	void listGroupAlbumsRejectsMissingAuthenticationWith401() throws Exception {
		mockMvc.perform(get("/api/media/groups/{groupId}/albums", groupId))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.status").value(401))
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
	}

	@Test
	void listGroupAlbumsRejectsInvalidGroupUuidWith400() throws Exception {
		String token = generateAccessToken(userId, List.of("ROLE_USER"));

		mockMvc.perform(get("/api/media/groups/{groupId}/albums", "not-a-uuid")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.status").value(400))
				.andExpect(jsonPath("$.code").value("INVALID_PARAMETER"));
	}

	@Test
	void getAlbumByIdAllowsGroupMemberForGroupMembersAlbum() throws Exception {
		UUID creatorId = UUID.randomUUID();
		Album album = saveAlbum(groupId, creatorId, "Shared Album", AlbumVisibility.GROUP_MEMBERS, Instant.now());

		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(true);
		String token = generateAccessToken(userId, List.of("ROLE_USER"));

		// Query param userId must not override authenticated SecurityContext userId
		mockMvc.perform(get("/api/media/albums/{albumId}", album.getId())
						.param("userId", creatorId.toString())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(album.getId().toString()))
				.andExpect(jsonPath("$.groupId").value(groupId.toString()))
				.andExpect(jsonPath("$.createdBy").value(creatorId.toString()))
				.andExpect(jsonPath("$.title").value("Shared Album"))
				.andExpect(jsonPath("$.visibility").value("GROUP_MEMBERS"));
	}

	@Test
	void getAlbumByIdAllowsCreatorForPrivateAlbum() throws Exception {
		Album album = saveAlbum(groupId, userId, "My Private Album", AlbumVisibility.PRIVATE, Instant.now());

		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(true);
		String token = generateAccessToken(userId, List.of("ROLE_USER"));

		mockMvc.perform(get("/api/media/albums/{albumId}", album.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(album.getId().toString()))
				.andExpect(jsonPath("$.visibility").value("PRIVATE"));
	}

	@Test
	void getAlbumByIdRejectsOtherGroupMemberForPrivateAlbumWith403() throws Exception {
		UUID creatorId = UUID.randomUUID();
		Album album = saveAlbum(groupId, creatorId, "Creator Private Album", AlbumVisibility.PRIVATE, Instant.now());

		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(true);
		String token = generateAccessToken(userId, List.of("ROLE_USER"));

		// Also verify query param userId cannot impersonate the creator
		mockMvc.perform(get("/api/media/albums/{albumId}", album.getId())
						.param("userId", creatorId.toString())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.status").value(403))
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));
	}

	@Test
	void getAlbumByIdAllowsRoleAdminForPrivateAlbum() throws Exception {
		UUID creatorId = UUID.randomUUID();
		Album album = saveAlbum(groupId, creatorId, "Creator Private Album", AlbumVisibility.PRIVATE, Instant.now());

		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(true);
		String adminToken = generateAccessToken(userId, List.of("ROLE_ADMIN"));

		mockMvc.perform(get("/api/media/albums/{albumId}", album.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(album.getId().toString()))
				.andExpect(jsonPath("$.visibility").value("PRIVATE"));
	}

	@Test
	void getAlbumByIdRejectsNonMemberWith403() throws Exception {
		Album album = saveAlbum(groupId, UUID.randomUUID(), "Shared Album", AlbumVisibility.GROUP_MEMBERS, Instant.now());

		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(false);
		String token = generateAccessToken(userId, List.of("ROLE_USER"));

		mockMvc.perform(get("/api/media/albums/{albumId}", album.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.status").value(403))
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));
	}

	@Test
	void getAlbumByIdReturns503WhenMembershipServiceUnavailable() throws Exception {
		Album album = saveAlbum(groupId, UUID.randomUUID(), "Shared Album", AlbumVisibility.GROUP_MEMBERS, Instant.now());

		when(groupMembershipClient.isGroupMember(groupId, userId))
				.thenThrow(new GroupMembershipUnavailableException("Group Service unavailable"));
		String token = generateAccessToken(userId, List.of("ROLE_USER"));

		mockMvc.perform(get("/api/media/albums/{albumId}", album.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.status").value(503))
				.andExpect(jsonPath("$.code").value("GROUP_MEMBERSHIP_UNAVAILABLE"));
	}

	@Test
	void getAlbumByIdReturns404ForUnknownAlbumId() throws Exception {
		String token = generateAccessToken(userId, List.of("ROLE_USER"));

		mockMvc.perform(get("/api/media/albums/{albumId}", UUID.randomUUID())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.status").value(404))
				.andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
	}

	@Test
	void getAlbumByIdRejectsInvalidAlbumUuidWith400() throws Exception {
		String token = generateAccessToken(userId, List.of("ROLE_USER"));

		mockMvc.perform(get("/api/media/albums/{albumId}", "not-a-uuid")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.status").value(400))
				.andExpect(jsonPath("$.code").value("INVALID_PARAMETER"));
	}

	@Test
	void getAlbumByIdRejectsMissingAuthenticationWith401() throws Exception {
		mockMvc.perform(get("/api/media/albums/{albumId}", UUID.randomUUID()))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.status").value(401))
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
	}

	@Test
	void updateAlbumCreatorUpdatesTitleAndPreservesImmutableAndOmittedFields() throws Exception {
		Instant createdAt = Instant.parse("2026-12-17T08:00:00Z");
		Album album = saveAlbum(groupId, userId, "Original Title", "Original Desc",
				AlbumVisibility.GROUP_MEMBERS, createdAt);

		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(true);
		String token = generateAccessToken(userId, List.of("ROLE_USER"));

		mockMvc.perform(patch("/api/media/albums/{albumId}", album.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{ "title": "Updated College Trip" }
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.title").value("Updated College Trip"))
				.andExpect(jsonPath("$.description").value("Original Desc"))
				.andExpect(jsonPath("$.visibility").value("GROUP_MEMBERS"))
				.andExpect(jsonPath("$.createdBy").value(userId.toString()))
				.andExpect(jsonPath("$.groupId").value(groupId.toString()));

		Album reloaded = albumRepository.findById(album.getId()).orElseThrow();
		assertEquals("Updated College Trip", reloaded.getTitle());
		assertEquals("Original Desc", reloaded.getDescription());
		assertEquals(userId, reloaded.getCreatedBy());
		assertEquals(groupId, reloaded.getGroupId());
		assertEquals(createdAt, reloaded.getCreatedAt());
		assertTrue(!reloaded.getUpdatedAt().isBefore(createdAt));
	}

	@Test
	void updateAlbumCreatorUpdatesDescriptionAndCanClearDescription() throws Exception {
		Album album = saveAlbum(groupId, userId, "Trip", "Initial Desc",
				AlbumVisibility.GROUP_MEMBERS, Instant.parse("2026-12-17T08:00:00Z"));

		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(true);
		String token = generateAccessToken(userId, List.of("ROLE_USER"));

		mockMvc.perform(patch("/api/media/albums/{albumId}", album.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{ "description": "Updated trip photos" }
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.title").value("Trip"))
				.andExpect(jsonPath("$.description").value("Updated trip photos"));

		mockMvc.perform(patch("/api/media/albums/{albumId}", album.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{ "description": null }
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.title").value("Trip"))
				.andExpect(jsonPath("$.description").doesNotExist());

		Album reloaded = albumRepository.findById(album.getId()).orElseThrow();
		assertNull(reloaded.getDescription());
	}

	@Test
	void updateAlbumCreatorUpdatesVisibility() throws Exception {
		Album album = saveAlbum(groupId, userId, "Trip", "Desc",
				AlbumVisibility.GROUP_MEMBERS, Instant.parse("2026-12-17T08:00:00Z"));

		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(true);
		String token = generateAccessToken(userId, List.of("ROLE_USER"));

		mockMvc.perform(patch("/api/media/albums/{albumId}", album.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{ "visibility": "PRIVATE" }
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.visibility").value("PRIVATE"))
				.andExpect(jsonPath("$.title").value("Trip"))
				.andExpect(jsonPath("$.description").value("Desc"));
	}

	@Test
	void updateAlbumRejectsEmptyRequestBlankTitleLongFieldsInvalidVisibilityAndUnknownFields() throws Exception {
		Album album = saveAlbum(groupId, userId, "Trip", "Desc",
				AlbumVisibility.GROUP_MEMBERS, Instant.now());
		String token = generateAccessToken(userId, List.of("ROLE_USER"));

		mockMvc.perform(patch("/api/media/albums/{albumId}", album.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

		mockMvc.perform(patch("/api/media/albums/{albumId}", album.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{ "title": "   " }
								"""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
				.andExpect(jsonPath("$.details[0].field").value("title"));

		mockMvc.perform(patch("/api/media/albums/{albumId}", album.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{ "title": "%s" }
								""".formatted("a".repeat(151))))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
				.andExpect(jsonPath("$.details[0].field").value("title"));

		mockMvc.perform(patch("/api/media/albums/{albumId}", album.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{ "description": "%s" }
								""".formatted("b".repeat(1001))))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
				.andExpect(jsonPath("$.details[0].field").value("description"));

		mockMvc.perform(patch("/api/media/albums/{albumId}", album.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{ "visibility": "PUBLIC_WORLD" }
								"""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST_BODY"));

		mockMvc.perform(patch("/api/media/albums/{albumId}", album.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{ "title": "Valid", "groupId": "%s" }
								""".formatted(UUID.randomUUID())))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
				.andExpect(jsonPath("$.details[0].field").value("groupId"));
	}

	@Test
	void updateAlbumDeniesNonCreatorOrdinaryMemberWith403() throws Exception {
		UUID creatorId = UUID.randomUUID();
		Album album = saveAlbum(groupId, creatorId, "Creator Album", null,
				AlbumVisibility.GROUP_MEMBERS, Instant.now());

		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(true);
		String token = generateAccessToken(userId, List.of("ROLE_USER"));

		mockMvc.perform(patch("/api/media/albums/{albumId}", album.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{ "title": "Hijacked" }
								"""))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.status").value(403))
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));
	}

	@Test
	void updateAlbumAllowsRoleAdminWhoIsGroupMemberAndDeniesNonMemberRoleAdmin() throws Exception {
		UUID creatorId = UUID.randomUUID();
		Album album = saveAlbum(groupId, creatorId, "Creator Album", null,
				AlbumVisibility.PRIVATE, Instant.now());

		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(true);
		String adminToken = generateAccessToken(userId, List.of("ROLE_ADMIN"));

		mockMvc.perform(patch("/api/media/albums/{albumId}", album.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{ "title": "Moderated Title" }
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.title").value("Moderated Title"))
				.andExpect(jsonPath("$.createdBy").value(creatorId.toString()));

		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(false);

		mockMvc.perform(patch("/api/media/albums/{albumId}", album.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{ "title": "Blocked" }
								"""))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));
	}

	@Test
	void updateAlbumHandlesNonMemberUnavailableAndUnknownAlbum() throws Exception {
		Album album = saveAlbum(groupId, userId, "Trip", null,
				AlbumVisibility.GROUP_MEMBERS, Instant.now());
		String token = generateAccessToken(userId, List.of("ROLE_USER"));

		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(false);
		mockMvc.perform(patch("/api/media/albums/{albumId}", album.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{ "title": "Updated" }
								"""))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));

		when(groupMembershipClient.isGroupMember(groupId, userId))
				.thenThrow(new GroupMembershipUnavailableException("Group Service unavailable"));
		mockMvc.perform(patch("/api/media/albums/{albumId}", album.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{ "title": "Updated" }
								"""))
				.andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.code").value("GROUP_MEMBERSHIP_UNAVAILABLE"));

		mockMvc.perform(patch("/api/media/albums/{albumId}", UUID.randomUUID())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{ "title": "Updated" }
								"""))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
	}

	@Test
	void deleteAlbumCreatorDeletesEmptyAlbumSuccessfully() throws Exception {
		Album album = saveAlbum(groupId, userId, "Empty Album", null,
				AlbumVisibility.GROUP_MEMBERS, Instant.now());

		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(true);
		String token = generateAccessToken(userId, List.of("ROLE_USER"));

		mockMvc.perform(delete("/api/media/albums/{albumId}", album.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isNoContent());

		assertFalse(albumRepository.findById(album.getId()).isPresent());
	}

	@Test
	void deleteAlbumRejectsAlbumContainingMediaWith409AndPreservesMediaRecords() throws Exception {
		Album album = saveAlbum(groupId, userId, "Album With Media", null,
				AlbumVisibility.GROUP_MEMBERS, Instant.now());
		Media media = saveMedia(album, groupId, userId);

		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(true);
		String token = generateAccessToken(userId, List.of("ROLE_USER"));

		mockMvc.perform(delete("/api/media/albums/{albumId}", album.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.status").value(409))
				.andExpect(jsonPath("$.code").value("CONFLICT"))
				.andExpect(jsonPath("$.path").value("/api/media/albums/" + album.getId()));

		assertTrue(albumRepository.findById(album.getId()).isPresent());
		assertTrue(mediaRepository.findById(media.getId()).isPresent());
	}

	@Test
	void deleteAlbumAllowsRoleAdminWhoIsGroupMemberAndDeniesNonMemberRoleAdmin() throws Exception {
		UUID creatorId = UUID.randomUUID();
		Album album = saveAlbum(groupId, creatorId, "Creator Album", null,
				AlbumVisibility.PRIVATE, Instant.now());

		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(false);
		String adminToken = generateAccessToken(userId, List.of("ROLE_ADMIN"));

		mockMvc.perform(delete("/api/media/albums/{albumId}", album.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));
		assertTrue(albumRepository.findById(album.getId()).isPresent());

		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(true);

		mockMvc.perform(delete("/api/media/albums/{albumId}", album.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
				.andExpect(status().isNoContent());
		assertFalse(albumRepository.findById(album.getId()).isPresent());
	}

	@Test
	void deleteAlbumDeniesOrdinaryNonCreatorMemberAndNonMember() throws Exception {
		UUID creatorId = UUID.randomUUID();
		Album album = saveAlbum(groupId, creatorId, "Creator Album", null,
				AlbumVisibility.GROUP_MEMBERS, Instant.now());
		String token = generateAccessToken(userId, List.of("ROLE_USER"));

		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(true);
		mockMvc.perform(delete("/api/media/albums/{albumId}", album.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));

		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(false);
		mockMvc.perform(delete("/api/media/albums/{albumId}", album.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));

		assertTrue(albumRepository.findById(album.getId()).isPresent());
	}

	@Test
	void deleteAlbumHandlesUnavailableUnknownInvalidUuidAndUnauthenticated() throws Exception {
		Album album = saveAlbum(groupId, userId, "Trip", null,
				AlbumVisibility.GROUP_MEMBERS, Instant.now());
		String token = generateAccessToken(userId, List.of("ROLE_USER"));

		when(groupMembershipClient.isGroupMember(groupId, userId))
				.thenThrow(new GroupMembershipUnavailableException("Group Service unavailable"));
		mockMvc.perform(delete("/api/media/albums/{albumId}", album.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.code").value("GROUP_MEMBERSHIP_UNAVAILABLE"));

		mockMvc.perform(delete("/api/media/albums/{albumId}", UUID.randomUUID())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));

		mockMvc.perform(delete("/api/media/albums/{albumId}", "not-a-uuid")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_PARAMETER"));

		mockMvc.perform(delete("/api/media/albums/{albumId}", album.getId()))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
	}

	private Media saveMedia(Album album, UUID targetGroupId, UUID uploadedBy) {
		Media media = new Media();
		media.setAlbum(album);
		media.setGroupId(targetGroupId);
		media.setUploadedBy(uploadedBy);
		media.setMediaType(com.circleup.media.entity.MediaType.IMAGE);
		media.setOriginalFilename("photo.jpg");
		media.setContentType("image/jpeg");
		media.setFileSizeBytes(1024L);
		media.setStorageBucket("circleup-media");
		media.setStorageKey("groups/" + targetGroupId + "/" + UUID.randomUUID() + ".jpg");
		media.setUploadStatus(UploadStatus.READY);
		return mediaRepository.saveAndFlush(media);
	}

	private Album saveAlbum(
			UUID targetGroupId,
			UUID createdBy,
			String title,
			String description,
			AlbumVisibility visibility,
			Instant createdAt
	) {
		Album album = new Album();
		album.setGroupId(targetGroupId);
		album.setCreatedBy(createdBy);
		album.setTitle(title);
		album.setDescription(description);
		album.setVisibility(visibility);
		album.setCreatedAt(createdAt);
		album.setUpdatedAt(createdAt);
		return albumRepository.saveAndFlush(album);
	}

	private Album saveAlbum(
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
