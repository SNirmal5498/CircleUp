package com.circleup.event.api;

import com.circleup.event.client.GroupMembershipClient;
import com.circleup.event.client.GroupMembershipUnavailableException;
import com.circleup.event.config.JwtProperties;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.ObjectMapper;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.hasSize;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class EventControllerTest {

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private ObjectMapper objectMapper;

	@Autowired
	private JwtProperties jwtProperties;

	@Autowired
	private StringRedisTemplate redisTemplate;

	@MockitoBean
	private GroupMembershipClient groupMembershipClient;

	private MockMvc mockMvc;

	@BeforeEach
	void setUp() {
		mockMvc = MockMvcBuilders.webAppContextSetup(context)
				.apply(springSecurity())
				.build();
	}

	@Test
	void supportsFullEventAndRsvpLifecycleAcrossAllEightEndpoints() throws Exception {
		UUID groupId = UUID.randomUUID();
		UUID creator = UUID.randomUUID();
		UUID member = UUID.randomUUID();
		UUID owner = UUID.randomUUID();
		UUID outsider = UUID.randomUUID();

		when(groupMembershipClient.isGroupMember(groupId, creator)).thenReturn(true);
		when(groupMembershipClient.isGroupMember(groupId, member)).thenReturn(true);
		when(groupMembershipClient.isGroupMember(groupId, owner)).thenReturn(true);
		when(groupMembershipClient.isGroupMember(groupId, outsider)).thenReturn(false);
		when(groupMembershipClient.isGroupOwner(groupId, owner)).thenReturn(true);
		when(groupMembershipClient.isGroupOwner(groupId, member)).thenReturn(false);

		String creatorToken = issueJwt(creator, 1L);
		String memberToken = issueJwt(member, 1L);
		String ownerToken = issueJwt(owner, 1L);
		String outsiderToken = issueJwt(outsider, 1L);

		OffsetDateTime start = OffsetDateTime.now().plusDays(3);
		OffsetDateTime end = start.plusHours(2);
		OffsetDateTime deadline = start.minusHours(4);

		String createJson = """
				{
				  "groupId": "%s",
				  "title": "Team Dinner",
				  "description": "Celebration dinner",
				  "location": "Indiranagar",
				  "startTime": "%s",
				  "endTime": "%s",
				  "rsvpDeadline": "%s",
				  "maxAttendees": 2
				}
				""".formatted(groupId, start, end, deadline);

		MvcResult createResult = mockMvc.perform(post("/api/events")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + creatorToken)
						.header("X-User-Id", outsider.toString())
						.contentType(MediaType.APPLICATION_JSON)
						.content(createJson))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.title").value("Team Dinner"))
				.andExpect(jsonPath("$.createdByUserId").value(creator.toString()))
				.andExpect(jsonPath("$.status").value("SCHEDULED"))
				.andReturn();

		String eventId = objectMapper.readTree(createResult.getResponse().getContentAsString())
				.get("id").asString();

		mockMvc.perform(get("/api/events/group/{groupId}", groupId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + memberToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$", hasSize(1)))
				.andExpect(jsonPath("$[0].id").value(eventId));

		mockMvc.perform(get("/api/events/{eventId}", eventId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + memberToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.location").value("Indiranagar"));

		// Outsider denied (403)
		mockMvc.perform(get("/api/events/{eventId}", eventId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + outsiderToken))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.status").value(403));

		// Regular non-creator member cannot update or cancel (403)
		String updateJson = """
				{
				  "title": "Team Dinner Updated",
				  "description": "Updated",
				  "location": "Koramangala",
				  "startTime": "%s",
				  "endTime": "%s",
				  "rsvpDeadline": "%s",
				  "maxAttendees": 2
				}
				""".formatted(start.plusHours(1), end.plusHours(1), deadline);

		mockMvc.perform(put("/api/events/{eventId}", eventId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + memberToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(updateJson))
				.andExpect(status().isForbidden());

		// Group owner can update (200)
		mockMvc.perform(put("/api/events/{eventId}", eventId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(updateJson))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.title").value("Team Dinner Updated"));

		// Member RSVPs GOING, updates to MAYBE, lists RSVPs, checks /me
		mockMvc.perform(post("/api/events/{eventId}/rsvps", eventId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + memberToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"status\":\"GOING\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.userId").value(member.toString()))
				.andExpect(jsonPath("$.status").value("GOING"));

		mockMvc.perform(post("/api/events/{eventId}/rsvps", eventId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + memberToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"status\":\"MAYBE\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("MAYBE"));

		mockMvc.perform(get("/api/events/{eventId}/rsvps", eventId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + creatorToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$", hasSize(1)));

		mockMvc.perform(get("/api/events/{eventId}/rsvps/me", eventId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + memberToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("MAYBE"));

		// Creator cancels event (200)
		mockMvc.perform(delete("/api/events/{eventId}", eventId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + creatorToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("CANCELLED"));
	}

	@Test
	void handlesUnauthenticatedInvalidUuidValidationNotFoundAndGroupOutage() throws Exception {
		UUID groupId = UUID.randomUUID();
		UUID userId = UUID.randomUUID();
		when(groupMembershipClient.isGroupMember(groupId, userId)).thenReturn(true);
		String token = issueJwt(userId, 1L);

		mockMvc.perform(get("/api/events/group/{groupId}", groupId))
				.andExpect(status().isUnauthorized());

		mockMvc.perform(get("/api/events/not-a-uuid")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isBadRequest());

		mockMvc.perform(post("/api/events")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.details").isArray());

		mockMvc.perform(get("/api/events/{eventId}", UUID.randomUUID())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isNotFound());

		when(groupMembershipClient.isGroupMember(groupId, userId))
				.thenThrow(new GroupMembershipUnavailableException("Group Service down"));
		mockMvc.perform(get("/api/events/group/{groupId}", groupId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isServiceUnavailable());
	}

	private String issueJwt(UUID userId, long version) {
		redisTemplate.opsForValue().set("circleup:auth:tv:" + userId, String.valueOf(version));
		Instant now = Instant.now();
		SecretKey key = Keys.hmacShaKeyFor(jwtProperties.getSecret().getBytes(StandardCharsets.UTF_8));
		return Jwts.builder()
				.id(UUID.randomUUID().toString())
				.issuer(jwtProperties.getIssuer())
				.subject(userId.toString())
				.claim("tokenType", "ACCESS")
				.claim("roles", List.of("ROLE_USER"))
				.claim("ver", version)
				.issuedAt(Date.from(now))
				.expiration(Date.from(now.plus(Duration.ofMinutes(15))))
				.signWith(key, Jwts.SIG.HS256)
				.compact();
	}
}
