package com.circleup.auth.controller;

import com.circleup.auth.model.AuthUser;
import com.circleup.auth.model.PlatformRole;
import com.circleup.auth.repository.AuthUserRepository;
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
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class AuthControllerIntegrationTest {

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private AuthUserRepository authUserRepository;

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
	}

	@Test
	void registerCreatesUserReturns201AndExcludesPasswordFields() throws Exception {
		String body = """
				{
				  "email": "NewMember@CircleUp.LOCAL",
				  "password": "StrongPass123!"
				}
				""";

		mockMvc.perform(post("/api/auth/register")
						.contentType(MediaType.APPLICATION_JSON)
						.content(body))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.accessToken").isNotEmpty())
				.andExpect(jsonPath("$.tokenType").value("Bearer"))
				.andExpect(jsonPath("$.expiresInSeconds").value(900))
				.andExpect(jsonPath("$.user.id").isNotEmpty())
				.andExpect(jsonPath("$.user.email").value("newmember@circleup.local"))
				.andExpect(jsonPath("$.user.roles[0]").value("ROLE_USER"))
				.andExpect(content().string(not(containsString("password"))))
				.andExpect(content().string(not(containsString("passwordHash"))));
	}

	@Test
	void loginSucceedsAndReturns200WithBearerToken() throws Exception {
		String registerBody = """
				{
				  "email": "loginuser@circleup.local",
				  "password": "StrongPass123!"
				}
				""";
		mockMvc.perform(post("/api/auth/register")
						.contentType(MediaType.APPLICATION_JSON)
						.content(registerBody))
				.andExpect(status().isCreated());

		String loginBody = """
				{
				  "email": "LOGINUSER@circleup.local",
				  "password": "StrongPass123!"
				}
				""";
		mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content(loginBody))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.accessToken").isNotEmpty())
				.andExpect(jsonPath("$.tokenType").value("Bearer"))
				.andExpect(jsonPath("$.expiresInSeconds").value(900))
				.andExpect(jsonPath("$.user.email").value("loginuser@circleup.local"))
				.andExpect(jsonPath("$.user.roles[0]").value("ROLE_USER"))
				.andExpect(content().string(not(containsString("password"))));
	}

	@Test
	void invalidRegistrationReturns400WithAdrErrorEnvelope() throws Exception {
		String invalidBody = """
				{
				  "email": "not-an-email",
				  "password": "short"
				}
				""";

		mockMvc.perform(post("/api/auth/register")
						.header("X-Request-Id", "req-test-400")
						.contentType(MediaType.APPLICATION_JSON)
						.content(invalidBody))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.timestamp").isNotEmpty())
				.andExpect(jsonPath("$.status").value(400))
				.andExpect(jsonPath("$.error").value("Bad Request"))
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
				.andExpect(jsonPath("$.message").value("Request validation failed."))
				.andExpect(jsonPath("$.path").value("/api/auth/register"))
				.andExpect(jsonPath("$.correlationId").value("req-test-400"))
				.andExpect(jsonPath("$.details[*].field", hasItem("email")))
				.andExpect(jsonPath("$.details[*].field", hasItem("password")));
	}

	@Test
	void duplicateEmailReturns409WithAdrErrorEnvelope() throws Exception {
		String body = """
				{
				  "email": "duplicate@circleup.local",
				  "password": "StrongPass123!"
				}
				""";

		mockMvc.perform(post("/api/auth/register")
						.contentType(MediaType.APPLICATION_JSON)
						.content(body))
				.andExpect(status().isCreated());

		String duplicateCaseBody = """
				{
				  "email": "DUPLICATE@CircleUp.local",
				  "password": "AnotherStrongPass123!"
				}
				""";
		mockMvc.perform(post("/api/auth/register")
						.contentType(MediaType.APPLICATION_JSON)
						.content(duplicateCaseBody))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.timestamp").isNotEmpty())
				.andExpect(jsonPath("$.status").value(409))
				.andExpect(jsonPath("$.error").value("Conflict"))
				.andExpect(jsonPath("$.code").value("EMAIL_ALREADY_EXISTS"))
				.andExpect(jsonPath("$.path").value("/api/auth/register"));
	}

	@Test
	void invalidCredentialsReturn401WithAdrErrorEnvelope() throws Exception {
		String registerBody = """
				{
				  "email": "valid@circleup.local",
				  "password": "StrongPass123!"
				}
				""";
		mockMvc.perform(post("/api/auth/register")
						.contentType(MediaType.APPLICATION_JSON)
						.content(registerBody))
				.andExpect(status().isCreated());

		String badPasswordBody = """
				{
				  "email": "valid@circleup.local",
				  "password": "WrongPassword!"
				}
				""";
		mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content(badPasswordBody))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.timestamp").isNotEmpty())
				.andExpect(jsonPath("$.status").value(401))
				.andExpect(jsonPath("$.error").value("Unauthorized"))
				.andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"))
				.andExpect(jsonPath("$.path").value("/api/auth/login"));
	}

	@Test
	void disabledAccountReturns403WithAdrErrorEnvelope() throws Exception {
		AuthUser disabledUser = new AuthUser(
				"disabled@circleup.local",
				passwordEncoder.encode("StrongPass123!"),
				PlatformRole.ROLE_USER
		);
		disabledUser.setEnabled(false);
		authUserRepository.saveAndFlush(disabledUser);

		String loginBody = """
				{
				  "email": "disabled@circleup.local",
				  "password": "StrongPass123!"
				}
				""";
		mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content(loginBody))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.timestamp").isNotEmpty())
				.andExpect(jsonPath("$.status").value(403))
				.andExpect(jsonPath("$.error").value("Forbidden"))
				.andExpect(jsonPath("$.code").value("ACCOUNT_DISABLED"))
				.andExpect(jsonPath("$.path").value("/api/auth/login"));
	}

	@Test
	void meWithoutJwtReturns401() throws Exception {
		mockMvc.perform(get("/api/auth/me"))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void meWithValidJwtReturnsAuthenticatedIdentityAndIgnoresClientUserId() throws Exception {
		String registerBody = """
				{
				  "email": "me-user@circleup.local",
				  "password": "StrongPass123!"
				}
				""";

		MvcResult result = mockMvc.perform(post("/api/auth/register")
						.contentType(MediaType.APPLICATION_JSON)
						.content(registerBody))
				.andExpect(status().isCreated())
				.andReturn();

		JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
		String accessToken = json.get("accessToken").asString();
		String expectedUserId = json.get("user").get("id").asString();

		mockMvc.perform(get("/api/auth/me?userId=spoofed-client-id")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(expectedUserId))
				.andExpect(jsonPath("$.roles[0]").value("ROLE_USER"))
				.andExpect(content().string(not(containsString("password"))))
				.andExpect(content().string(not(containsString("passwordHash"))))
				.andExpect(content().string(not(containsString("spoofed-client-id"))));
	}
}
