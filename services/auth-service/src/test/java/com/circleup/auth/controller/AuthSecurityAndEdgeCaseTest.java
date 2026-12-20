package com.circleup.auth.controller;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.circleup.auth.config.JwtProperties;
import com.circleup.auth.model.AuthUser;
import com.circleup.auth.model.PlatformRole;
import com.circleup.auth.repository.AuthUserRepository;
import com.circleup.auth.security.JwtService;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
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

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
		"circleup.rate-limit.key-prefix=circleup:test:edge-cases",
		"circleup.rate-limit.login.max-requests=200",
		"circleup.rate-limit.register.max-requests=200",
		"circleup.rate-limit.brute-force.max-failed-attempts=50"
})
@ActiveProfiles("test")
class AuthSecurityAndEdgeCaseTest {

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private AuthUserRepository authUserRepository;

	@Autowired
	private PasswordEncoder passwordEncoder;

	@Autowired
	private JwtService jwtService;

	@Autowired
	private JwtProperties jwtProperties;

	private MockMvc mockMvc;

	@BeforeEach
	void setUp() {
		mockMvc = MockMvcBuilders.webAppContextSetup(context)
				.apply(springSecurity())
				.build();
	}

	@Test
	void registerPersistsBcryptHashNotPlaintextPassword() throws Exception {
		String email = "bcrypt-check-" + UUID.randomUUID() + "@circleup.local";
		String rawPassword = "VerySecret!Password123";
		String body = """
				{
				  "email": "%s",
				  "password": "%s"
				}
				""".formatted(email, rawPassword);

		mockMvc.perform(post("/api/auth/register")
						.contentType(MediaType.APPLICATION_JSON)
						.content(body))
				.andExpect(status().isCreated())
				.andExpect(content().string(not(containsString(rawPassword))));

		AuthUser persisted = authUserRepository.findByEmailIgnoreCase(email).orElseThrow();
		assertNotEquals(rawPassword, persisted.getPasswordHash());
		assertTrue(persisted.getPasswordHash().startsWith("$2"));
		assertTrue(passwordEncoder.matches(rawPassword, persisted.getPasswordHash()));
	}

	@Test
	void registerRejectsInvalidEmailsWeakPasswordsMissingFieldsAndMultiByteOverflow() throws Exception {
		List<String> invalidEmails = List.of("plainaddress", "user@", "@circleup.local", "user name@circleup.local");
		for (String badEmail : invalidEmails) {
			String payload = """
					{
					  "email": "%s",
					  "password": "StrongPass123!"
					}
					""".formatted(badEmail);
			mockMvc.perform(post("/api/auth/register")
							.contentType(MediaType.APPLICATION_JSON)
							.content(payload))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
					.andExpect(jsonPath("$.details[*].field", hasItem("email")));
		}

		List<String> invalidPasswords = List.of("", "        ", "1234567", "é".repeat(40));
		for (String badPassword : invalidPasswords) {
			String payload = """
					{
					  "email": "pwcheck@circleup.local",
					  "password": "%s"
					}
					""".formatted(badPassword);
			mockMvc.perform(post("/api/auth/register")
							.contentType(MediaType.APPLICATION_JSON)
							.content(payload))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
					.andExpect(jsonPath("$.details[*].field", hasItem("password")));
		}

		mockMvc.perform(post("/api/auth/register")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

		mockMvc.perform(post("/api/auth/register")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{not-valid-json"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));

		mockMvc.perform(post("/api/auth/register")
						.contentType(MediaType.TEXT_PLAIN)
						.content("plain text"))
				.andExpect(status().isUnsupportedMediaType())
				.andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"));

		mockMvc.perform(get("/api/auth/register"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

		AuthUser methodUser = authUserRepository.saveAndFlush(
				new AuthUser("method.check." + System.nanoTime() + "@circleup.local", "$2a$10$hashhashhashhashhashhashhashhashhashhashhashhash", PlatformRole.ROLE_USER)
		);
		String token = jwtService.generateAccessToken(methodUser.getId().toString(), List.of("ROLE_USER"), methodUser.getTokenVersion());
		mockMvc.perform(get("/api/auth/register")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isMethodNotAllowed())
				.andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
	}

	@Test
	void concurrentRegistrationsWithSameEmailAllowExactlyOneAndReturn409ForOthers() throws Exception {
		String email = "concurrent-" + UUID.randomUUID() + "@circleup.local";
		String body = """
				{
				  "email": "%s",
				  "password": "StrongPass123!"
				}
				""".formatted(email);

		int threads = 6;
		ExecutorService pool = Executors.newFixedThreadPool(threads);
		CountDownLatch ready = new CountDownLatch(threads);
		CountDownLatch start = new CountDownLatch(1);
		List<Callable<Integer>> tasks = new ArrayList<>();

		for (int i = 0; i < threads; i++) {
			tasks.add(() -> {
				ready.countDown();
				start.await(5, TimeUnit.SECONDS);
				MvcResult result = mockMvc.perform(post("/api/auth/register")
								.contentType(MediaType.APPLICATION_JSON)
								.content(body))
						.andReturn();
				return result.getResponse().getStatus();
			});
		}

		List<Future<Integer>> futures = new ArrayList<>();
		for (Callable<Integer> task : tasks) {
			futures.add(pool.submit(task));
		}
		assertTrue(ready.await(5, TimeUnit.SECONDS));
		start.countDown();

		int createdCount = 0;
		int conflictCount = 0;
		for (Future<Integer> future : futures) {
			int status = future.get(10, TimeUnit.SECONDS);
			if (status == 201) {
				createdCount++;
			} else if (status == 409) {
				conflictCount++;
			}
		}
		pool.shutdownNow();

		assertEquals(1, createdCount);
		assertEquals(threads - 1, conflictCount);
	}

	@Test
	void loginRejectsUnregisteredEmailMalformedJsonAndWrongHttpMethod() throws Exception {
		String unregisteredBody = """
				{
				  "email": "does-not-exist@circleup.local",
				  "password": "StrongPass123!"
				}
				""";

		mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content(unregisteredBody))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"))
				.andExpect(jsonPath("$.message").value("Invalid email or password."));

		mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{broken"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));

		mockMvc.perform(get("/api/auth/login"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

		AuthUser methodUser = authUserRepository.saveAndFlush(
				new AuthUser("method.check." + System.nanoTime() + "@circleup.local", "$2a$10$hashhashhashhashhashhashhashhashhashhashhashhash", PlatformRole.ROLE_USER)
		);
		String token = jwtService.generateAccessToken(methodUser.getId().toString(), List.of("ROLE_USER"), methodUser.getTokenVersion());
		mockMvc.perform(get("/api/auth/login")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isMethodNotAllowed())
				.andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
	}

	@Test
	void meEndpointRejectsAllInvalidJwtVariantsAndHandlesRoleClaimsSafely() throws Exception {
		SecretKey realKey = Keys.hmacShaKeyFor(jwtProperties.getSecret().getBytes(StandardCharsets.UTF_8));
		SecretKey wrongKey = Keys.hmacShaKeyFor("wrong-signing-secret-key-at-least-32-bytes".getBytes(StandardCharsets.UTF_8));
		Instant now = Instant.now();

		String validToken = jwtService.generateAccessToken("user-abc", List.of("ROLE_USER"));
		String wrongSecretToken = Jwts.builder()
				.issuer(jwtProperties.getIssuer())
				.subject("user-abc")
				.claim("tokenType", "ACCESS")
				.issuedAt(Date.from(now))
				.expiration(Date.from(now.plus(Duration.ofMinutes(15))))
				.signWith(wrongKey, Jwts.SIG.HS256)
				.compact();
		String wrongIssuerToken = Jwts.builder()
				.issuer("evil-issuer")
				.subject("user-abc")
				.claim("tokenType", "ACCESS")
				.issuedAt(Date.from(now))
				.expiration(Date.from(now.plus(Duration.ofMinutes(15))))
				.signWith(realKey, Jwts.SIG.HS256)
				.compact();
		String missingSubToken = Jwts.builder()
				.issuer(jwtProperties.getIssuer())
				.claim("tokenType", "ACCESS")
				.issuedAt(Date.from(now))
				.expiration(Date.from(now.plus(Duration.ofMinutes(15))))
				.signWith(realKey, Jwts.SIG.HS256)
				.compact();
		String refreshToken = Jwts.builder()
				.issuer(jwtProperties.getIssuer())
				.subject("user-abc")
				.claim("tokenType", "REFRESH")
				.issuedAt(Date.from(now))
				.expiration(Date.from(now.plus(Duration.ofMinutes(15))))
				.signWith(realKey, Jwts.SIG.HS256)
				.compact();
		String expiredToken = new JwtService(jwtProperties, Clock.fixed(now.minus(Duration.ofHours(1)), ZoneOffset.UTC))
				.generateAccessToken("user-abc", List.of("ROLE_USER"));

		// Incorrect Authorization header schemes
		mockMvc.perform(get("/api/auth/me").header(HttpHeaders.AUTHORIZATION, "Basic dXNlcjpwYXNz"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
		mockMvc.perform(get("/api/auth/me").header(HttpHeaders.AUTHORIZATION, "Token " + validToken))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
		mockMvc.perform(get("/api/auth/me").header(HttpHeaders.AUTHORIZATION, "bearer " + validToken))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
		mockMvc.perform(get("/api/auth/me").header(HttpHeaders.AUTHORIZATION, "Bearer "))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("INVALID_TOKEN"));

		// Invalid JWT claims/signatures
		for (String badJwt : List.of("not-a-jwt", "a.b", wrongSecretToken, wrongIssuerToken, missingSubToken, refreshToken)) {
			mockMvc.perform(get("/api/auth/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + badJwt))
					.andExpect(status().isUnauthorized())
					.andExpect(jsonPath("$.code").value("INVALID_TOKEN"))
					.andExpect(content().string(not(containsString(badJwt))));
		}

		mockMvc.perform(get("/api/auth/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + expiredToken))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("TOKEN_EXPIRED"));

		AuthUser roleTestUser = authUserRepository.saveAndFlush(
				new AuthUser("role.claims." + System.nanoTime() + "@circleup.local", "$2a$10$hashhashhashhashhashhashhashhashhashhashhashhash", PlatformRole.ROLE_USER)
		);
		String roleTestUserId = roleTestUser.getId().toString();

		// Non-list roles claim must not grant escalated authorities or throw 500
		String nonListRolesToken = Jwts.builder()
				.issuer(jwtProperties.getIssuer())
				.subject(roleTestUserId)
				.claim("tokenType", "ACCESS")
				.claim("ver", 0L)
				.claim("roles", "ROLE_ADMIN")
				.issuedAt(Date.from(now))
				.expiration(Date.from(now.plus(Duration.ofMinutes(15))))
				.signWith(realKey, Jwts.SIG.HS256)
				.compact();

		mockMvc.perform(get("/api/auth/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + nonListRolesToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(roleTestUserId))
				.andExpect(jsonPath("$.roles").isEmpty());

		// Mixed invalid entries inside roles list are ignored safely
		String mixedRolesToken = Jwts.builder()
				.issuer(jwtProperties.getIssuer())
				.subject(roleTestUserId)
				.claim("tokenType", "ACCESS")
				.claim("ver", 0L)
				.claim("roles", Arrays.asList("ROLE_USER", "", "  ", 99, null))
				.issuedAt(Date.from(now))
				.expiration(Date.from(now.plus(Duration.ofMinutes(15))))
				.signWith(realKey, Jwts.SIG.HS256)
				.compact();

		mockMvc.perform(get("/api/auth/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + mixedRolesToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.roles.length()").value(1))
				.andExpect(jsonPath("$.roles[0]").value("ROLE_USER"));
	}

	@Test
	void logsNeverLeakPasswordsRawEmailsOrJwtTokens() throws Exception {
		Logger authLogger = (Logger) LoggerFactory.getLogger("com.circleup.auth");
		ListAppender<ILoggingEvent> listAppender = new ListAppender<>();
		listAppender.start();
		authLogger.addAppender(listAppender);

		String secretPassword = "UniqueLogSecret#Password99";
		String sensitiveEmail = "log-privacy-" + UUID.randomUUID() + "@circleup.local";
		String registerBody = """
				{
				  "email": "%s",
				  "password": "%s"
				}
				""".formatted(sensitiveEmail, secretPassword);

		try {
			MvcResult regResult = mockMvc.perform(post("/api/auth/register")
							.contentType(MediaType.APPLICATION_JSON)
							.content(registerBody))
					.andExpect(status().isCreated())
					.andReturn();

			String badLoginBody = """
					{
					  "email": "%s",
					  "password": "%s"
					}
					""".formatted(sensitiveEmail, "WrongLogSecret#Password88");
			mockMvc.perform(post("/api/auth/login")
							.contentType(MediaType.APPLICATION_JSON)
							.content(badLoginBody))
					.andExpect(status().isUnauthorized());

			String bogusJwt = "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJzZW5zaXRpdmUifQ.invalidsig12345";
			mockMvc.perform(get("/api/auth/me")
							.header(HttpHeaders.AUTHORIZATION, "Bearer " + bogusJwt))
					.andExpect(status().isUnauthorized());

			assertFalse(regResult.getResponse().getContentAsString().contains(secretPassword));
			for (ILoggingEvent event : listAppender.list) {
				String message = event.getFormattedMessage();
				assertFalse(message.contains(secretPassword));
				assertFalse(message.contains("WrongLogSecret#Password88"));
				assertFalse(message.contains(sensitiveEmail));
				assertFalse(message.contains(bogusJwt));
			}
		} finally {
			authLogger.detachAppender(listAppender);
			listAppender.stop();
		}
	}
}
