package com.circleup.notification.controller;

import com.circleup.notification.dto.CreateNotificationCommand;
import com.circleup.notification.dto.NotificationResponse;
import com.circleup.notification.entity.NotificationReferenceType;
import com.circleup.notification.entity.NotificationType;
import com.circleup.notification.repository.NotificationPreferenceRepository;
import com.circleup.notification.repository.NotificationRepository;
import com.circleup.notification.security.AccessTokenVersionStore;
import com.circleup.notification.service.NotificationService;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class NotificationControllerIntegrationTest {

	private static final String TEST_SECRET = "test-only-notification-jwt-signing-secret-32-bytes";
	private static final String TEST_ISSUER = "circleup-auth-service-test";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private NotificationService notificationService;

	@Autowired
	private NotificationRepository notificationRepository;

	@Autowired
	private NotificationPreferenceRepository preferenceRepository;

	@MockitoBean
	private AccessTokenVersionStore tokenVersionStore;

	private UUID userA;
	private UUID userB;

	@BeforeEach
	void setUp() {
		notificationRepository.deleteAll();
		preferenceRepository.deleteAll();
		userA = UUID.randomUUID();
		userB = UUID.randomUUID();
		when(tokenVersionStore.validateTokenVersion(eq(userA), anyLong()))
				.thenReturn(AccessTokenVersionStore.ValidationStatus.VALID);
		when(tokenVersionStore.validateTokenVersion(eq(userB), anyLong()))
				.thenReturn(AccessTokenVersionStore.ValidationStatus.VALID);
	}

	@Test
	void enforcesAuthenticationRevocationAndFailClosed503() throws Exception {
		mockMvc.perform(get("/api/notifications"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

		when(tokenVersionStore.validateTokenVersion(eq(userA), eq(99L)))
				.thenReturn(AccessTokenVersionStore.ValidationStatus.REVOKED);
		mockMvc.perform(get("/api/notifications")
						.header(HttpHeaders.AUTHORIZATION, bearer(userA, 99L)))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("TOKEN_REVOKED"));

		when(tokenVersionStore.validateTokenVersion(eq(userA), eq(50L)))
				.thenReturn(AccessTokenVersionStore.ValidationStatus.UNAVAILABLE);
		mockMvc.perform(get("/api/notifications")
						.header(HttpHeaders.AUTHORIZATION, bearer(userA, 50L)))
				.andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.code").value("AUTH_REVOCATION_UNAVAILABLE"));
	}

	@Test
	void supportsListingUnreadCountMarkReadMarkAllAndCrossUserIsolation() throws Exception {
		NotificationResponse n1 = notificationService.createNotification(new CreateNotificationCommand(
				userA, userB, NotificationType.GROUP_INVITATION, "Invite", "Join Hiking",
				NotificationReferenceType.INVITATION, UUID.randomUUID(), UUID.randomUUID(), "dedup-n1"
		)).orElseThrow();
		notificationService.createNotification(new CreateNotificationCommand(
				userA, userB, NotificationType.EXPENSE_CREATED, "Expense", "Lunch ₹400",
				NotificationReferenceType.EXPENSE, UUID.randomUUID(), UUID.randomUUID(), null
		)).orElseThrow();
		NotificationResponse bNotification = notificationService.createNotification(new CreateNotificationCommand(
				userB, userA, NotificationType.CALL_STARTED, "Call", "Started",
				NotificationReferenceType.CALL, UUID.randomUUID(), UUID.randomUUID(), null
		)).orElseThrow();

		mockMvc.perform(get("/api/notifications")
						.header(HttpHeaders.AUTHORIZATION, bearer(userA, 1L))
						.param("page", "0").param("size", "10"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElements").value(2));

		mockMvc.perform(get("/api/notifications/unread-count")
						.header(HttpHeaders.AUTHORIZATION, bearer(userA, 1L)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.unreadCount").value(2));

		// User A cannot mark User B's notification read
		mockMvc.perform(patch("/api/notifications/{id}/read", bNotification.id())
						.header(HttpHeaders.AUTHORIZATION, bearer(userA, 1L)))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));

		mockMvc.perform(patch("/api/notifications/{id}/read", n1.id())
						.header(HttpHeaders.AUTHORIZATION, bearer(userA, 1L)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.read").value(true));

		mockMvc.perform(get("/api/notifications")
						.header(HttpHeaders.AUTHORIZATION, bearer(userA, 1L))
						.param("unreadOnly", "true"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElements").value(1));

		mockMvc.perform(post("/api/notifications/read-all")
						.header(HttpHeaders.AUTHORIZATION, bearer(userA, 1L)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.updatedCount").value(1));

		mockMvc.perform(get("/api/notifications/unread-count")
						.header(HttpHeaders.AUTHORIZATION, bearer(userA, 1L)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.unreadCount").value(0));
	}

	@Test
	void supportsDefaultAndUpdatedPreferencesAndValidatesInput() throws Exception {
		mockMvc.perform(get("/api/notifications/preferences")
						.header(HttpHeaders.AUTHORIZATION, bearer(userA, 1L)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.inAppEnabled").value(true))
				.andExpect(jsonPath("$.groupEventsEnabled").value(true));

		mockMvc.perform(put("/api/notifications/preferences")
						.header(HttpHeaders.AUTHORIZATION, bearer(userA, 1L))
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"inAppEnabled":true,"groupEventsEnabled":false,"expenseEventsEnabled":true,"callEventsEnabled":true,"reportEventsEnabled":false}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.groupEventsEnabled").value(false))
				.andExpect(jsonPath("$.reportEventsEnabled").value(false));

		mockMvc.perform(put("/api/notifications/preferences")
						.header(HttpHeaders.AUTHORIZATION, bearer(userA, 1L))
						.contentType(MediaType.APPLICATION_JSON)
						.content("{}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

		mockMvc.perform(put("/api/notifications/preferences")
						.header(HttpHeaders.AUTHORIZATION, bearer(userA, 1L))
						.contentType(MediaType.APPLICATION_JSON)
						.content("{bad-json"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST_BODY"));
	}

	@Test
	void enforcesDatabaseIdempotencyUnderConcurrentDuplicateCreation() throws Exception {
		String sharedKey = "concurrent-dedup-" + UUID.randomUUID();
		CreateNotificationCommand cmd = new CreateNotificationCommand(
				userA, userB, NotificationType.REPORT_DECISION, "Report updated",
				"Your report has been resolved.", NotificationReferenceType.REPORT,
				UUID.randomUUID(), null, sharedKey
		);

		ExecutorService pool = Executors.newFixedThreadPool(4);
		try {
			List<Callable<Optional<NotificationResponse>>> tasks = new ArrayList<>();
			for (int i = 0; i < 4; i++) {
				tasks.add(() -> notificationService.createNotification(cmd));
			}
			List<Future<Optional<NotificationResponse>>> results = pool.invokeAll(tasks);
			List<UUID> ids = new ArrayList<>();
			for (Future<Optional<NotificationResponse>> future : results) {
				Optional<NotificationResponse> response = future.get();
				assertThat(response).isPresent();
				ids.add(response.get().id());
			}
			assertThat(ids.stream().distinct().count()).isEqualTo(1);
			assertThat(notificationRepository.count()).isEqualTo(1);
		} finally {
			pool.shutdownNow();
		}
	}

	private static String bearer(UUID userId, long tokenVersion) {
		SecretKey key = Keys.hmacShaKeyFor(TEST_SECRET.getBytes(StandardCharsets.UTF_8));
		Instant now = Instant.now();
		String jwt = Jwts.builder()
				.subject(userId.toString())
				.issuer(TEST_ISSUER)
				.issuedAt(Date.from(now))
				.expiration(Date.from(now.plusSeconds(600)))
				.claim("tokenType", "ACCESS")
				.claim("ver", tokenVersion)
				.claim("roles", List.of("ROLE_USER"))
				.signWith(key, Jwts.SIG.HS256)
				.compact();
		return "Bearer " + jwt;
	}
}
