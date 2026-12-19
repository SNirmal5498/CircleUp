package com.circleup.auth.controller;

import com.circleup.auth.exception.AdminOperationNotAllowedException;
import com.circleup.auth.model.AuthAuditEventType;
import com.circleup.auth.model.AuthUser;
import com.circleup.auth.model.PasswordResetToken;
import com.circleup.auth.model.PlatformRole;
import com.circleup.auth.repository.AuthAuditLogRepository;
import com.circleup.auth.repository.AuthUserRepository;
import com.circleup.auth.repository.PasswordResetTokenRepository;
import com.circleup.auth.service.AdminUserService;
import com.circleup.auth.service.EmailVerificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
class AdminConcurrencyAndJwtRevocationIntegrationTest {

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private AuthUserRepository authUserRepository;

	@Autowired
	private PasswordResetTokenRepository passwordResetTokenRepository;

	@Autowired
	private AuthAuditLogRepository auditLogRepository;

	@Autowired
	private AdminUserService adminUserService;

	@Autowired
	private PasswordEncoder passwordEncoder;

	@Autowired
	private ObjectMapper objectMapper;

	private MockMvc mockMvc;

	@BeforeEach
	void setUp() {
		mockMvc = MockMvcBuilders.webAppContextSetup(context)
				.apply(springSecurity())
				.build();
		passwordResetTokenRepository.deleteAll();
		auditLogRepository.deleteAll();
		authUserRepository.deleteAll();
	}

	@Test
	void concurrentMutualAdminDemotionAlwaysLeavesAtLeastOneActiveAdmin() throws Exception {
		AuthUser adminA = createUser("race.a." + System.nanoTime() + "@circleup.test", "AdminPass123!", PlatformRole.ROLE_ADMIN);
		AuthUser adminB = createUser("race.b." + System.nanoTime() + "@circleup.test", "AdminPass123!", PlatformRole.ROLE_ADMIN);

		AtomicInteger successes = new AtomicInteger();
		AtomicInteger blocked = new AtomicInteger();
		CountDownLatch startGate = new CountDownLatch(1);
		ExecutorService pool = Executors.newFixedThreadPool(2);

		try {
			Future<?> f1 = pool.submit(() -> {
				await(startGate);
				try {
					adminUserService.updateUserRole(adminA.getId(), adminB.getId(), "ROLE_USER");
					successes.incrementAndGet();
				} catch (AdminOperationNotAllowedException ex) {
					blocked.incrementAndGet();
				}
			});
			Future<?> f2 = pool.submit(() -> {
				await(startGate);
				try {
					adminUserService.updateUserRole(adminB.getId(), adminA.getId(), "ROLE_USER");
					successes.incrementAndGet();
				} catch (AdminOperationNotAllowedException ex) {
					blocked.incrementAndGet();
				}
			});

			startGate.countDown();
			f1.get(15, TimeUnit.SECONDS);
			f2.get(15, TimeUnit.SECONDS);
		} finally {
			pool.shutdownNow();
		}

		long remainingActiveAdmins = authUserRepository.countByRoleAndEnabledTrue(PlatformRole.ROLE_ADMIN);
		assertThat(remainingActiveAdmins).isGreaterThanOrEqualTo(1L);
		assertThat(successes.get()).isEqualTo(1);
		assertThat(blocked.get()).isEqualTo(1);
	}

	@Test
	void concurrentMutualAdminDisableAlwaysLeavesAtLeastOneActiveAdmin() throws Exception {
		AuthUser adminA = createUser("disable.a." + System.nanoTime() + "@circleup.test", "AdminPass123!", PlatformRole.ROLE_ADMIN);
		AuthUser adminB = createUser("disable.b." + System.nanoTime() + "@circleup.test", "AdminPass123!", PlatformRole.ROLE_ADMIN);

		AtomicInteger successes = new AtomicInteger();
		AtomicInteger blocked = new AtomicInteger();
		CountDownLatch startGate = new CountDownLatch(1);
		ExecutorService pool = Executors.newFixedThreadPool(2);

		try {
			Future<?> f1 = pool.submit(() -> {
				await(startGate);
				try {
					adminUserService.updateUserStatus(adminA.getId(), adminB.getId(), false);
					successes.incrementAndGet();
				} catch (AdminOperationNotAllowedException ex) {
					blocked.incrementAndGet();
				}
			});
			Future<?> f2 = pool.submit(() -> {
				await(startGate);
				try {
					adminUserService.updateUserStatus(adminB.getId(), adminA.getId(), false);
					successes.incrementAndGet();
				} catch (AdminOperationNotAllowedException ex) {
					blocked.incrementAndGet();
				}
			});

			startGate.countDown();
			f1.get(15, TimeUnit.SECONDS);
			f2.get(15, TimeUnit.SECONDS);
		} finally {
			pool.shutdownNow();
		}

		long remainingActiveAdmins = authUserRepository.countByRoleAndEnabledTrue(PlatformRole.ROLE_ADMIN);
		assertThat(remainingActiveAdmins).isGreaterThanOrEqualTo(1L);
		assertThat(successes.get()).isEqualTo(1);
		assertThat(blocked.get()).isEqualTo(1);
	}

	@Test
	void disablingAndReenablingUserImmediatelyRevokesOldAccessJwt() throws Exception {
		AuthUser admin = createUser("adm.rev." + System.nanoTime() + "@circleup.test", "AdminPass123!", PlatformRole.ROLE_ADMIN);
		AuthUser member = createUser("mem.rev." + System.nanoTime() + "@circleup.test", "MemberPass123!", PlatformRole.ROLE_USER);

		String adminToken = loginAndGetAccessToken(admin.getEmail(), "AdminPass123!");
		String oldMemberToken = loginAndGetAccessToken(member.getEmail(), "MemberPass123!");

		// Valid before disable
		mockMvc.perform(get("/api/auth/me")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + oldMemberToken))
				.andExpect(status().isOk());

		// Disable user
		mockMvc.perform(patch("/api/admin/users/" + member.getId() + "/status")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"enabled\":false}"))
				.andExpect(status().isOk());

		// Old JWT is immediately rejected
		mockMvc.perform(get("/api/auth/me")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + oldMemberToken))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("TOKEN_REVOKED"));

		// Re-enable user
		mockMvc.perform(patch("/api/admin/users/" + member.getId() + "/status")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"enabled\":true}"))
				.andExpect(status().isOk());

		// Pre-disable JWT STILL fails after re-enable
		mockMvc.perform(get("/api/auth/me")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + oldMemberToken))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("TOKEN_REVOKED"));

		// Fresh login works with a new token
		String freshToken = loginAndGetAccessToken(member.getEmail(), "MemberPass123!");
		mockMvc.perform(get("/api/auth/me")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + freshToken))
				.andExpect(status().isOk());

		assertThat(auditLogRepository.findAll()).anyMatch(l ->
				l.getEventType() == AuthAuditEventType.TOKEN_VERSION_INCREMENTED);
	}

	@Test
	void demotingAdminImmediatelyRevokesAdminAccessJwt() throws Exception {
		AuthUser actingAdmin = createUser("adm.keep." + System.nanoTime() + "@circleup.test", "AdminPass123!", PlatformRole.ROLE_ADMIN);
		AuthUser targetAdmin = createUser("adm.demote." + System.nanoTime() + "@circleup.test", "AdminPass123!", PlatformRole.ROLE_ADMIN);

		String actingToken = loginAndGetAccessToken(actingAdmin.getEmail(), "AdminPass123!");
		String oldTargetAdminToken = loginAndGetAccessToken(targetAdmin.getEmail(), "AdminPass123!");

		// Target can access admin endpoint before demotion
		mockMvc.perform(get("/api/admin/users")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + oldTargetAdminToken))
				.andExpect(status().isOk());

		// Demote targetAdmin -> ROLE_USER
		mockMvc.perform(patch("/api/admin/users/" + targetAdmin.getId() + "/role")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + actingToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"role\":\"ROLE_USER\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.role").value("ROLE_USER"));

		// Old ADMIN JWT is immediately revoked
		mockMvc.perform(get("/api/admin/users")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + oldTargetAdminToken))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("TOKEN_REVOKED"));

		// New login returns ROLE_USER and receives 403 on admin endpoints
		String newMemberToken = loginAndGetAccessToken(targetAdmin.getEmail(), "AdminPass123!");
		mockMvc.perform(get("/api/admin/users")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + newMemberToken))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));
	}

	@Test
	void passwordChangeAndPasswordResetImmediatelyRevokeExistingAccessJwt() throws Exception {
		String email = "pwd.rev." + System.nanoTime() + "@circleup.test";
		AuthUser user = createUser(email, "PasswordOne123!", PlatformRole.ROLE_USER);

		String tokenBeforeChange = loginAndGetAccessToken(email, "PasswordOne123!");

		// Change password
		mockMvc.perform(post("/api/auth/change-password")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenBeforeChange)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"currentPassword\":\"PasswordOne123!\",\"newPassword\":\"PasswordTwo123!\"}"))
				.andExpect(status().isOk());

		// Token issued before password change is immediately revoked
		mockMvc.perform(get("/api/auth/me")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenBeforeChange))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("TOKEN_REVOKED"));

		// Login with new password succeeds
		String tokenBeforeReset = loginAndGetAccessToken(email, "PasswordTwo123!");

		// Insert a known single-use password reset token hash for deterministic verification
		String rawResetToken = "reset-token-" + System.nanoTime();
		PasswordResetToken resetEntity = new PasswordResetToken(
				user,
				EmailVerificationService.sha256Hex(rawResetToken),
				Instant.now().plusSeconds(600),
				Instant.now()
		);
		passwordResetTokenRepository.saveAndFlush(resetEntity);

		// Reset password
		mockMvc.perform(post("/api/auth/reset-password")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"token":"%s","newPassword":"PasswordThree123!"}
								""".formatted(rawResetToken)))
				.andExpect(status().isOk());

		// Token issued before reset is immediately revoked
		mockMvc.perform(get("/api/auth/me")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenBeforeReset))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("TOKEN_REVOKED"));

		// New login with reset password works
		String finalToken = loginAndGetAccessToken(email, "PasswordThree123!");
		mockMvc.perform(get("/api/auth/me")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + finalToken))
				.andExpect(status().isOk());

		// Confirm no secrets leaked in audit logs
		List<String> serializedLogs = auditLogRepository.findAll().stream()
				.map(Object::toString)
				.toList();
		assertThat(serializedLogs).noneMatch(s ->
				s.contains("PasswordOne123!") || s.contains("PasswordTwo123!")
						|| s.contains("PasswordThree123!") || s.contains(rawResetToken)
						|| s.contains(tokenBeforeChange) || s.contains(tokenBeforeReset));
	}

	private AuthUser createUser(String email, String rawPassword, PlatformRole role) {
		return authUserRepository.saveAndFlush(new AuthUser(email, passwordEncoder.encode(rawPassword), role));
	}

	private String loginAndGetAccessToken(String email, String password) throws Exception {
		MvcResult result = mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"email":"%s","password":"%s"}
								""".formatted(email, password)))
				.andExpect(status().isOk())
				.andReturn();
		JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString());
		return root.get("accessToken").asText();
	}

	private static void await(CountDownLatch latch) {
		try {
			latch.await(5, TimeUnit.SECONDS);
		} catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException(ex);
		}
	}
}
