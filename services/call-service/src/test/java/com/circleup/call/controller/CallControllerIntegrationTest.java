package com.circleup.call.controller;

import com.circleup.call.client.GroupMembershipClient;
import com.circleup.call.livekit.LiveKitClient;
import com.circleup.call.livekit.LiveKitUnavailableException;
import com.circleup.call.security.AccessTokenVersionStore;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CallControllerIntegrationTest {

	private static final String TEST_SECRET = "test-only-call-service-jwt-signing-secret-32-bytes";
	private static final String TEST_ISSUER = "circleup-auth-service-test";

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private AccessTokenVersionStore tokenVersionStore;

	@MockitoBean
	private GroupMembershipClient groupMembershipClient;

	@MockitoBean
	private LiveKitClient liveKitClient;

	private UUID ownerId;
	private UUID otherId;
	private UUID groupId;
	private String ownerJwt;
	private String otherJwt;

	@BeforeEach
	void setUp() {
		ownerId = UUID.randomUUID();
		otherId = UUID.randomUUID();
		groupId = UUID.randomUUID();
		ownerJwt = signJwt(ownerId);
		otherJwt = signJwt(otherId);
		when(tokenVersionStore.validateTokenVersion(any(UUID.class), anyLong()))
				.thenReturn(AccessTokenVersionStore.ValidationStatus.VALID);
	}

	private String signJwt(UUID userId) {
		SecretKey key = Keys.hmacShaKeyFor(TEST_SECRET.getBytes(StandardCharsets.UTF_8));
		Instant now = Instant.now();
		return Jwts.builder()
				.issuer(TEST_ISSUER)
				.subject(userId.toString())
				.claim("tokenType", "ACCESS")
				.claim("ver", 0)
				.claim("roles", List.of("ROLE_MEMBER"))
				.issuedAt(Date.from(now))
				.expiration(Date.from(now.plusSeconds(900)))
				.signWith(key, Jwts.SIG.HS256)
				.compact();
	}

	@Test
	void rejectsMissingJwtAndValkeyOutage() throws Exception {
		mockMvc.perform(get("/api/calls/groups/" + groupId))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

		when(tokenVersionStore.validateTokenVersion(any(UUID.class), anyLong()))
				.thenReturn(AccessTokenVersionStore.ValidationStatus.UNAVAILABLE);
		mockMvc.perform(get("/api/calls/groups/" + groupId)
						.header("Authorization", "Bearer " + ownerJwt))
				.andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.code").value("AUTH_REVOCATION_UNAVAILABLE"));
	}

	@Test
	void fullCallLifecycleThroughH2AndFlyway() throws Exception {
		when(groupMembershipClient.isGroupMember(groupId, ownerId)).thenReturn(true);
		when(groupMembershipClient.isGroupMember(groupId, otherId)).thenReturn(false);
		when(liveKitClient.generateParticipantToken(anyString(), any()))
				.thenReturn(new LiveKitClient.LiveKitAccessToken("lk-jwt", "wss://livekit.local", Instant.now().plusSeconds(900)));

		// Start call -> 201
		String body = """
				{"groupId":"%s","callType":"VIDEO"}
				""".formatted(groupId);
		String startResp = mockMvc.perform(post("/api/calls")
						.header("Authorization", "Bearer " + ownerJwt)
						.contentType(MediaType.APPLICATION_JSON)
						.content(body))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.livekitToken").value("lk-jwt"))
				.andExpect(jsonPath("$.call.status").value("ACTIVE"))
				.andReturn().getResponse().getContentAsString();

		String callId = tools.jackson.databind.json.JsonMapper.builder().build()
				.readTree(startResp).get("call").get("id").asText();

		// Non-member rejected -> 403
		mockMvc.perform(get("/api/calls/" + callId)
						.header("Authorization", "Bearer " + otherJwt))
				.andExpect(status().isForbidden());

		// List group calls -> 200
		mockMvc.perform(get("/api/calls/groups/" + groupId)
						.header("Authorization", "Bearer " + ownerJwt))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].id").value(callId));

		// Leave call -> 200
		mockMvc.perform(post("/api/calls/" + callId + "/leave")
						.header("Authorization", "Bearer " + ownerJwt))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("LEFT"));

		// Rejoin -> 200
		mockMvc.perform(post("/api/calls/" + callId + "/join")
						.header("Authorization", "Bearer " + ownerJwt))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.livekitToken").value("lk-jwt"));

		// End call -> 200
		mockMvc.perform(post("/api/calls/" + callId + "/end")
						.header("Authorization", "Bearer " + ownerJwt))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("ENDED"));
	}

	@Test
	void returns503WhenLiveKitUnavailable() throws Exception {
		when(groupMembershipClient.isGroupMember(groupId, ownerId)).thenReturn(true);
		doThrow(new LiveKitUnavailableException("LiveKit disabled")).when(liveKitClient).createRoom(anyString());

		String body = """
				{"groupId":"%s","callType":"AUDIO"}
				""".formatted(groupId);
		mockMvc.perform(post("/api/calls")
						.header("Authorization", "Bearer " + ownerJwt)
						.contentType(MediaType.APPLICATION_JSON)
						.content(body))
				.andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.code").value("LIVEKIT_UNAVAILABLE"));
	}

	@Test
	void rejectsInvalidCallTypeMalformedJsonAndMissingFieldsAndAcceptsValidAudio() throws Exception {
		when(groupMembershipClient.isGroupMember(groupId, ownerId)).thenReturn(true);
		when(liveKitClient.generateParticipantToken(anyString(), any()))
				.thenReturn(new LiveKitClient.LiveKitAccessToken("lk-audio", "wss://livekit.local", Instant.now().plusSeconds(900)));

		// Invalid callType enum -> 400 INVALID_REQUEST_BODY
		mockMvc.perform(post("/api/calls")
						.header("Authorization", "Bearer " + ownerJwt)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"groupId":"%s","callType":"INVALID"}
								""".formatted(groupId)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST_BODY"));

		// Malformed JSON -> 400 INVALID_REQUEST_BODY
		mockMvc.perform(post("/api/calls")
						.header("Authorization", "Bearer " + ownerJwt)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{not valid json"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST_BODY"));

		// Missing required fields -> 400 VALIDATION_ERROR
		mockMvc.perform(post("/api/calls")
						.header("Authorization", "Bearer " + ownerJwt)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

		// Valid AUDIO request -> 201
		mockMvc.perform(post("/api/calls")
						.header("Authorization", "Bearer " + ownerJwt)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"groupId":"%s","callType":"AUDIO"}
								""".formatted(groupId)))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.call.callType").value("AUDIO"))
				.andExpect(jsonPath("$.call.status").value("ACTIVE"));
	}
}
