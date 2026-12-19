package com.circleup.auth.controller;

import com.circleup.auth.config.AdminBootstrapProperties;
import com.circleup.auth.model.AuthAuditEventType;
import com.circleup.auth.model.AuthAuditLog;
import com.circleup.auth.model.AuthAuditOutcome;
import com.circleup.auth.model.AuthUser;
import com.circleup.auth.model.PlatformRole;
import com.circleup.auth.repository.AuthAuditLogRepository;
import com.circleup.auth.repository.AuthUserRepository;
import com.circleup.auth.service.AdminBootstrapService;
import com.circleup.auth.service.AuthAuditService;
import jakarta.servlet.http.Cookie;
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

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
class AdminUserManagementIntegrationTest {

	private static final String REFRESH_COOKIE_NAME = "circleup_refresh_token";
	private static final String ALLOWED_ORIGIN = "http://localhost:5173";

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private AuthUserRepository authUserRepository;

	@Autowired
	private AuthAuditLogRepository auditLogRepository;

	@Autowired
	private AuthAuditService auditService;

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
		auditLogRepository.deleteAll();
		authUserRepository.deleteAll();
	}

	@Test
	void unauthenticatedRequestsReturn401AndNormalUsersReceive403WithAudit() throws Exception {
		AuthUser member = createUser("member.denied." + System.nanoTime() + "@circleup.test", "MemberPass123!", PlatformRole.ROLE_USER);
		String memberToken = loginAndGetAccessToken(member.getEmail(), "MemberPass123!");

		// Unauthenticated -> 401
		mockMvc.perform(get("/api/admin/users"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

		mockMvc.perform(get("/api/admin/users/" + member.getId()))
				.andExpect(status().isUnauthorized());

		mockMvc.perform(patch("/api/admin/users/" + member.getId() + "/status")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"enabled\":false}"))
				.andExpect(status().isUnauthorized());

		mockMvc.perform(patch("/api/admin/users/" + member.getId() + "/role")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"role\":\"ROLE_ADMIN\"}"))
				.andExpect(status().isUnauthorized());

		// Normal ROLE_USER -> 403 + ADMIN_ACTION_DENIED audit
		mockMvc.perform(get("/api/admin/users")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + memberToken))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));

		mockMvc.perform(patch("/api/admin/users/" + member.getId() + "/role")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + memberToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"role\":\"ROLE_ADMIN\"}"))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));

		List<AuthAuditLog> deniedLogs = auditLogRepository.findAll().stream()
				.filter(entry -> entry.getEventType() == AuthAuditEventType.ADMIN_ACTION_DENIED)
				.toList();
		assertThat(deniedLogs).hasSize(2);
		assertThat(deniedLogs).allSatisfy(entry -> {
			assertThat(entry.getOutcome()).isEqualTo(AuthAuditOutcome.FAILURE);
			assertThat(entry.getUserId()).isEqualTo(member.getId());
		});
	}

	@Test
	void publicRegistrationAlwaysCreatesRoleUserEvenIfClientSendsRoleAdmin() throws Exception {
		String email = "no.escalation." + System.nanoTime() + "@circleup.test";

		MvcResult result = mockMvc.perform(post("/api/auth/register")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"email":"%s","password":"SafePassword123!","role":"ROLE_ADMIN"}
								""".formatted(email)))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.user.roles[0]").value("ROLE_USER"))
				.andReturn();

		AuthUser stored = authUserRepository.findByEmailIgnoreCase(email).orElseThrow();
		assertThat(stored.getRole()).isEqualTo(PlatformRole.ROLE_USER);
		assertThat(result.getResponse().getContentAsString()).doesNotContain("ROLE_ADMIN");
	}

	@Test
	void adminCanListFilterSortAndInspectUsersWithoutExposingSecrets() throws Exception {
		AuthUser admin = createUser("admin.list." + System.nanoTime() + "@circleup.test", "AdminPass123!", PlatformRole.ROLE_ADMIN);
		AuthUser alice = createUser("alice.search@circleup.test", "UserPass123!", PlatformRole.ROLE_USER);
		AuthUser bob = createUser("bob.disabled@circleup.test", "UserPass123!", PlatformRole.ROLE_USER);
		bob.setEnabled(false);
		authUserRepository.saveAndFlush(bob);

		String adminToken = loginAndGetAccessToken(admin.getEmail(), "AdminPass123!");

		// List all sorted desc
		MvcResult listResult = mockMvc.perform(get("/api/admin/users")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
						.param("page", "0")
						.param("size", "10")
						.param("sort", "desc"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElements").value(3))
				.andExpect(jsonPath("$.page").value(0))
				.andExpect(jsonPath("$.size").value(10))
				.andReturn();

		String listJson = listResult.getResponse().getContentAsString();
		assertThat(listJson).doesNotContain("passwordHash", "password_hash", "refreshToken", "$2a$");

		// Filter by email substring
		mockMvc.perform(get("/api/admin/users")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
						.param("email", "alice.search"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElements").value(1))
				.andExpect(jsonPath("$.items[0].id").value(alice.getId().toString()));

		// Filter by enabled=false
		mockMvc.perform(get("/api/admin/users")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
						.param("enabled", "false"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElements").value(1))
				.andExpect(jsonPath("$.items[0].id").value(bob.getId().toString()));

		// Filter by role=ROLE_ADMIN
		mockMvc.perform(get("/api/admin/users")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
						.param("role", "ROLE_ADMIN"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElements").value(1))
				.andExpect(jsonPath("$.items[0].id").value(admin.getId().toString()));

		// View details
		MvcResult detailResult = mockMvc.perform(get("/api/admin/users/" + alice.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(alice.getId().toString()))
				.andExpect(jsonPath("$.email").value(alice.getEmail()))
				.andExpect(jsonPath("$.role").value("ROLE_USER"))
				.andExpect(jsonPath("$.enabled").value(true))
				.andExpect(jsonPath("$.emailVerified").value(false))
				.andExpect(jsonPath("$.createdAt").exists())
				.andReturn();

		assertThat(detailResult.getResponse().getContentAsString())
				.doesNotContain("passwordHash", "password_hash", "refreshToken", "$2a$");

		// Not found -> 404
		mockMvc.perform(get("/api/admin/users/" + UUID.randomUUID())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("USER_NOT_FOUND"));

		// Malformed UUID -> 400
		mockMvc.perform(get("/api/admin/users/not-a-uuid")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_PARAMETER"));

		// Audit verification
		List<AuthAuditEventType> events = auditLogRepository.findAll().stream()
				.map(AuthAuditLog::getEventType)
				.toList();
		assertThat(events).contains(
				AuthAuditEventType.ADMIN_USER_LISTED,
				AuthAuditEventType.ADMIN_USER_DETAILS_VIEWED
		);
	}

	@Test
	void disableUserRevokesRefreshTokensBlocksLoginAndRefreshThenReenableWorks() throws Exception {
		AuthUser admin = createUser("admin.status." + System.nanoTime() + "@circleup.test", "AdminPass123!", PlatformRole.ROLE_ADMIN);
		AuthUser member = createUser("member.status." + System.nanoTime() + "@circleup.test", "MemberPass123!", PlatformRole.ROLE_USER);

		String adminToken = loginAndGetAccessToken(admin.getEmail(), "AdminPass123!");
		Cookie memberRefreshCookie = loginAndGetRefreshCookie(member.getEmail(), "MemberPass123!");

		// Disable user
		mockMvc.perform(patch("/api/admin/users/" + member.getId() + "/status")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"enabled\":false}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.enabled").value(false));

		// Disabled user cannot log in
		mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"email":"%s","password":"MemberPass123!"}
								""".formatted(member.getEmail())))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("ACCOUNT_DISABLED"));

		// Disabled user's existing refresh token is revoked and cannot refresh
		mockMvc.perform(post("/api/auth/refresh")
						.header(HttpHeaders.ORIGIN, ALLOWED_ORIGIN)
						.cookie(memberRefreshCookie))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("INVALID_REFRESH_TOKEN"));

		// Re-enable user
		mockMvc.perform(patch("/api/admin/users/" + member.getId() + "/status")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"enabled\":true}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.enabled").value(true));

		// Re-enabled user can log in again, old revoked refresh token still rejected
		mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"email":"%s","password":"MemberPass123!"}
								""".formatted(member.getEmail())))
				.andExpect(status().isOk());

		mockMvc.perform(post("/api/auth/refresh")
						.header(HttpHeaders.ORIGIN, ALLOWED_ORIGIN)
						.cookie(memberRefreshCookie))
				.andExpect(status().isUnauthorized());

		List<AuthAuditLog> logs = auditLogRepository.findAll();
		assertThat(logs).anyMatch(l -> l.getEventType() == AuthAuditEventType.ADMIN_USER_DISABLED
				&& l.getUserId().equals(admin.getId())
				&& l.getMetadata().contains("targetUserId=" + member.getId()));
		assertThat(logs).anyMatch(l -> l.getEventType() == AuthAuditEventType.ADMIN_USER_ENABLED
				&& l.getUserId().equals(admin.getId())
				&& l.getMetadata().contains("targetUserId=" + member.getId()));
	}

	@Test
	void adminRoleChangesSelfLockoutSelfDemotionAndLastAdminProtectionWork() throws Exception {
		AuthUser admin1 = createUser("admin1." + System.nanoTime() + "@circleup.test", "AdminPass123!", PlatformRole.ROLE_ADMIN);
		AuthUser member = createUser("member.role." + System.nanoTime() + "@circleup.test", "MemberPass123!", PlatformRole.ROLE_USER);

		String admin1Token = loginAndGetAccessToken(admin1.getEmail(), "AdminPass123!");

		// Self-disable blocked
		mockMvc.perform(patch("/api/admin/users/" + admin1.getId() + "/status")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + admin1Token)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"enabled\":false}"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("ADMIN_OPERATION_NOT_ALLOWED"));

		// Self-demotion blocked
		mockMvc.perform(patch("/api/admin/users/" + admin1.getId() + "/role")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + admin1Token)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"role\":\"ROLE_USER\"}"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("ADMIN_OPERATION_NOT_ALLOWED"));

		// Promote member to ROLE_ADMIN
		mockMvc.perform(patch("/api/admin/users/" + member.getId() + "/role")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + admin1Token)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"role\":\"ROLE_ADMIN\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.role").value("ROLE_ADMIN"));

		// Now admin1 can demote member back to ROLE_USER because admin1 remains active
		mockMvc.perform(patch("/api/admin/users/" + member.getId() + "/role")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + admin1Token)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"role\":\"ROLE_USER\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.role").value("ROLE_USER"));

		// Verify ADMIN_USER_ROLE_CHANGED audit records
		List<AuthAuditLog> roleLogs = auditLogRepository.findAll().stream()
				.filter(l -> l.getEventType() == AuthAuditEventType.ADMIN_USER_ROLE_CHANGED)
				.toList();
		assertThat(roleLogs).hasSize(2);
		assertThat(roleLogs).allSatisfy(l -> {
			assertThat(l.getUserId()).isEqualTo(admin1.getId());
			assertThat(l.getMetadata()).contains("targetUserId=" + member.getId());
		});
	}

	@Test
	void paginationAndInputValidationRejectInvalidValues() throws Exception {
		AuthUser admin = createUser("admin.validate." + System.nanoTime() + "@circleup.test", "AdminPass123!", PlatformRole.ROLE_ADMIN);
		String adminToken = loginAndGetAccessToken(admin.getEmail(), "AdminPass123!");

		// Invalid size > 100
		mockMvc.perform(get("/api/admin/users")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
						.param("size", "101"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

		// Invalid size < 1
		mockMvc.perform(get("/api/admin/users")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
						.param("size", "0"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

		// Invalid page < 0
		mockMvc.perform(get("/api/admin/users")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
						.param("page", "-1"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

		// Invalid sort
		mockMvc.perform(get("/api/admin/users")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
						.param("sort", "sideways"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

		// Invalid role filter
		mockMvc.perform(get("/api/admin/users")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
						.param("role", "SUPER_ADMIN"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

		// Invalid role update
		mockMvc.perform(patch("/api/admin/users/" + admin.getId() + "/role")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"role\":\"ROOT\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

		// Missing enabled flag
		mockMvc.perform(patch("/api/admin/users/" + admin.getId() + "/status")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
	}

	@Test
	void bootstrapAdminRecordsAdminBootstrapCompletedAuditEvent() {
		AdminBootstrapProperties props = new AdminBootstrapProperties();
		props.setEnabled(true);
		props.setEmail("boot.admin." + System.nanoTime() + "@circleup.test");
		props.setPassword("BootstrapAdminPass123!");

		AdminBootstrapService bootstrapService =
				new AdminBootstrapService(props, authUserRepository, passwordEncoder, auditService);

		AdminBootstrapService.BootstrapOutcome outcome = bootstrapService.bootstrapIfEnabled();
		assertThat(outcome).isEqualTo(AdminBootstrapService.BootstrapOutcome.CREATED);

		AuthUser created = authUserRepository.findByEmailIgnoreCase(props.getEmail()).orElseThrow();
		assertThat(created.getRole()).isEqualTo(PlatformRole.ROLE_ADMIN);

		assertThat(auditLogRepository.findAll()).anyMatch(entry ->
				entry.getEventType() == AuthAuditEventType.ADMIN_BOOTSTRAP_COMPLETED
						&& entry.getOutcome() == AuthAuditOutcome.SUCCESS
						&& created.getId().equals(entry.getUserId())
						&& (entry.getMetadata() == null || !entry.getMetadata().contains("BootstrapAdminPass123!")));
	}

	private AuthUser createUser(String email, String rawPassword, PlatformRole role) {
		AuthUser user = new AuthUser(email, passwordEncoder.encode(rawPassword), role);
		return authUserRepository.saveAndFlush(user);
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

	private Cookie loginAndGetRefreshCookie(String email, String password) throws Exception {
		MvcResult result = mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"email":"%s","password":"%s"}
								""".formatted(email, password)))
				.andExpect(status().isOk())
				.andReturn();
		Cookie cookie = result.getResponse().getCookie(REFRESH_COOKIE_NAME);
		assertThat(cookie).isNotNull();
		return cookie;
	}
}
