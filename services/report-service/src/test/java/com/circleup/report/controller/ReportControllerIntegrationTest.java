package com.circleup.report.controller;

import com.circleup.report.dto.CreateReportRequest;
import com.circleup.report.dto.ModerationDecisionRequest;
import com.circleup.report.entity.ReportReason;
import com.circleup.report.entity.ReportStatus;
import com.circleup.report.entity.ReportTargetType;
import com.circleup.report.repository.ModerationActionRepository;
import com.circleup.report.repository.ReportRepository;
import com.circleup.report.security.AccessTokenVersionStore;
import com.circleup.report.service.ReportService;
import com.circleup.report.service.ResourceConflictException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ReportControllerIntegrationTest {

	private static final String TEST_SECRET = "test-only-report-service-jwt-signing-secret-32-bytes";
	private static final String TEST_ISSUER = "circleup-auth-service-test";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private ReportService reportService;

	@Autowired
	private ReportRepository reportRepository;

	@Autowired
	private ModerationActionRepository moderationActionRepository;

	@MockitoBean
	private AccessTokenVersionStore tokenVersionStore;

	@MockitoBean
	private StringRedisTemplate stringRedisTemplate;

	private UUID reporterId;
	private UUID otherId;
	private UUID adminId;
	private UUID targetId;
	private String reporterJwt;
	private String otherJwt;
	private String adminJwt;

	@BeforeEach
	void setUp() {
		reporterId = UUID.randomUUID();
		otherId = UUID.randomUUID();
		adminId = UUID.randomUUID();
		targetId = UUID.randomUUID();
		reporterJwt = signJwt(reporterId, List.of("ROLE_USER"));
		otherJwt = signJwt(otherId, List.of("ROLE_USER"));
		adminJwt = signJwt(adminId, List.of("ROLE_ADMIN"));
		when(tokenVersionStore.validateTokenVersion(any(UUID.class), anyLong()))
				.thenReturn(AccessTokenVersionStore.ValidationStatus.VALID);
		when(stringRedisTemplate.execute(any(RedisScript.class), anyList(), any(), any(), any(), any()))
				.thenReturn(1L);
	}

	private String signJwt(UUID userId, List<String> roles) {
		SecretKey key = Keys.hmacShaKeyFor(TEST_SECRET.getBytes(StandardCharsets.UTF_8));
		Instant now = Instant.now();
		return Jwts.builder()
				.issuer(TEST_ISSUER)
				.subject(userId.toString())
				.claim("tokenType", "ACCESS")
				.claim("ver", 0)
				.claim("roles", roles)
				.issuedAt(Date.from(now))
				.expiration(Date.from(now.plusSeconds(900)))
				.signWith(key, Jwts.SIG.HS256)
				.compact();
	}

	@Test
	void enforcesAuthenticationRevocationAndValkeyOutage() throws Exception {
		mockMvc.perform(get("/api/reports/me"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

		mockMvc.perform(get("/api/reports/me")
						.header("Authorization", "Bearer bad.jwt.value"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("INVALID_TOKEN"));

		when(tokenVersionStore.validateTokenVersion(any(UUID.class), anyLong()))
				.thenReturn(AccessTokenVersionStore.ValidationStatus.REVOKED);
		mockMvc.perform(get("/api/reports/me")
						.header("Authorization", "Bearer " + reporterJwt))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("TOKEN_REVOKED"));

		when(tokenVersionStore.validateTokenVersion(any(UUID.class), anyLong()))
				.thenReturn(AccessTokenVersionStore.ValidationStatus.UNAVAILABLE);
		mockMvc.perform(get("/api/reports/me")
						.header("Authorization", "Bearer " + reporterJwt))
				.andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.code").value("AUTH_REVOCATION_UNAVAILABLE"));
	}

	@Test
	void fullLifecycleOwnershipAndAdminAuthorizationThroughH2AndFlyway() throws Exception {
		String body = """
				{"targetType":"USER","targetId":"%s","reason":"SPAM","description":"Spamming group chat"}
				""".formatted(targetId);

		// Create report -> 201
		String createResp = mockMvc.perform(post("/api/reports")
						.header("Authorization", "Bearer " + reporterJwt)
						.contentType(MediaType.APPLICATION_JSON)
						.content(body))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.status").value("PENDING"))
				.andExpect(jsonPath("$.reporterUserId").value(reporterId.toString()))
				.andReturn().getResponse().getContentAsString();

		String reportId = JsonMapper.builder().build().readTree(createResp).get("id").asText();

		// Duplicate open report -> 409
		mockMvc.perform(post("/api/reports")
						.header("Authorization", "Bearer " + reporterJwt)
						.contentType(MediaType.APPLICATION_JSON)
						.content(body))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("CONFLICT"));

		// Reporter sees own report in /me with stable PageResponse envelope
		mockMvc.perform(get("/api/reports/me")
						.header("Authorization", "Bearer " + reporterJwt))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content[0].id").value(reportId))
				.andExpect(jsonPath("$.page").value(0))
				.andExpect(jsonPath("$.size").value(20))
				.andExpect(jsonPath("$.totalElements").value(1))
				.andExpect(jsonPath("$.totalPages").value(1))
				.andExpect(jsonPath("$.first").value(true))
				.andExpect(jsonPath("$.last").value(true));

		// Other user cannot view report -> 403
		mockMvc.perform(get("/api/reports/" + reportId)
						.header("Authorization", "Bearer " + otherJwt))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));

		// Non-admin cannot access moderation endpoints -> 403
		mockMvc.perform(get("/api/reports")
						.header("Authorization", "Bearer " + reporterJwt))
				.andExpect(status().isForbidden());
		mockMvc.perform(post("/api/reports/" + reportId + "/review")
						.header("Authorization", "Bearer " + reporterJwt))
				.andExpect(status().isForbidden());
		mockMvc.perform(post("/api/reports/" + reportId + "/decision")
						.header("Authorization", "Bearer " + reporterJwt)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"decision":"RESOLVED","resolutionNote":"hack"}
								"""))
				.andExpect(status().isForbidden());

		// Admin queue filter -> 200
		mockMvc.perform(get("/api/reports?status=PENDING&targetType=USER")
						.header("Authorization", "Bearer " + adminJwt))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElements").value(org.hamcrest.Matchers.greaterThanOrEqualTo(1)));

		// Admin start review -> UNDER_REVIEW
		mockMvc.perform(post("/api/reports/" + reportId + "/review")
						.header("Authorization", "Bearer " + adminJwt))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("UNDER_REVIEW"))
				.andExpect(jsonPath("$.assignedAdminId").value(adminId.toString()))
				.andExpect(jsonPath("$.moderationActions[0].actionType").value("START_REVIEW"));

		// Admin resolve -> RESOLVED
		mockMvc.perform(post("/api/reports/" + reportId + "/decision")
						.header("Authorization", "Bearer " + adminJwt)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"decision":"RESOLVED","resolutionNote":"Reviewed and documented."}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("RESOLVED"))
				.andExpect(jsonPath("$.moderationActions.length()").value(2));

		// Terminal transition rejected -> 409
		mockMvc.perform(post("/api/reports/" + reportId + "/decision")
						.header("Authorization", "Bearer " + adminJwt)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"decision":"REJECTED","resolutionNote":"Changed mind"}
								"""))
				.andExpect(status().isConflict());

		// Re-reporting same target after resolution succeeds -> 201
		mockMvc.perform(post("/api/reports")
						.header("Authorization", "Bearer " + reporterJwt)
						.contentType(MediaType.APPLICATION_JSON)
						.content(body))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.status").value("PENDING"));
	}

	@Test
	void rejectsMalformedJsonInvalidEnumAndMissingFields() throws Exception {
		mockMvc.perform(post("/api/reports")
						.header("Authorization", "Bearer " + reporterJwt)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{not-json"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST_BODY"));

		mockMvc.perform(post("/api/reports")
						.header("Authorization", "Bearer " + reporterJwt)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"targetType":"INVALID","targetId":"%s","reason":"SPAM"}
								""".formatted(targetId)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST_BODY"));

		mockMvc.perform(post("/api/reports")
						.header("Authorization", "Bearer " + reporterJwt)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
	}

	@Test
	void handlesConcurrentDuplicateSubmissionsAndDecisionsSafely() throws Exception {
		UUID raceReporter = UUID.randomUUID();
		UUID raceTarget = UUID.randomUUID();
		CreateReportRequest req = new CreateReportRequest(ReportTargetType.GROUP, raceTarget, ReportReason.SCAM_FRAUD, "race");

		ExecutorService pool = Executors.newFixedThreadPool(2);
		try {
			CountDownLatch startDup = new CountDownLatch(1);
			Future<Integer> c1 = pool.submit(() -> {
				startDup.await();
				try { reportService.createReport(raceReporter, req); return 201; }
				catch (ResourceConflictException ex) { return 409; }
			});
			Future<Integer> c2 = pool.submit(() -> {
				startDup.await();
				try { reportService.createReport(raceReporter, req); return 201; }
				catch (ResourceConflictException ex) { return 409; }
			});
			startDup.countDown();
			List<Integer> createStatuses = List.of(c1.get(), c2.get()).stream().sorted().toList();
			assertEquals(List.of(201, 409), createStatuses);

			UUID reportId = reportRepository.findByReporterUserIdOrderByCreatedAtDesc(
					raceReporter, org.springframework.data.domain.PageRequest.of(0, 5)
			).getContent().getFirst().getId();

			CountDownLatch startDec = new CountDownLatch(1);
			ModerationDecisionRequest dReq = new ModerationDecisionRequest(ReportStatus.RESOLVED, "final");
			Future<Integer> d1 = pool.submit(() -> {
				startDec.await();
				try { reportService.decideReport(adminId, true, reportId, dReq); return 200; }
				catch (ResourceConflictException ex) { return 409; }
			});
			Future<Integer> d2 = pool.submit(() -> {
				startDec.await();
				try { reportService.decideReport(adminId, true, reportId, dReq); return 200; }
				catch (ResourceConflictException ex) { return 409; }
			});
			startDec.countDown();
			List<Integer> decStatuses = List.of(d1.get(), d2.get()).stream().sorted().toList();
			assertEquals(List.of(200, 409), decStatuses);
			assertTrue(moderationActionRepository.findByReportIdOrderByCreatedAtAsc(reportId).size() == 1);
		} finally {
			pool.shutdownNow();
		}
	}
}
