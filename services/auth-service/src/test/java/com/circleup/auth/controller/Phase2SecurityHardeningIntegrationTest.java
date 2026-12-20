package com.circleup.auth.controller;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.circleup.auth.config.RateLimitProperties;
import com.circleup.auth.config.RefreshTokenProperties;
import com.circleup.auth.exception.ApiErrorResponseFactory;
import com.circleup.auth.exception.ForbiddenOriginException;
import com.circleup.auth.exception.RateLimitServiceUnavailableException;
import com.circleup.auth.model.AuthUser;
import com.circleup.auth.model.PasswordResetToken;
import com.circleup.auth.model.PlatformRole;
import com.circleup.auth.repository.AuthUserRepository;
import com.circleup.auth.repository.PasswordResetTokenRepository;
import com.circleup.auth.security.AuthRateLimitFilter;
import com.circleup.auth.security.ClientIpResolver;
import com.circleup.auth.security.RateLimiter;
import com.circleup.auth.security.RefreshTokenCookieSupport;
import com.circleup.auth.service.AuthAuditService;
import com.circleup.auth.service.EmailVerificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
		"circleup.rate-limit.key-prefix=circleup:auth:phase2-test",
		"circleup.rate-limit.verify-email.max-requests=2",
		"circleup.rate-limit.reset-password.max-requests=2",
		"circleup.rate-limit.change-password.max-requests=2",
		"circleup.rate-limit.admin.max-requests=2"
})
@ActiveProfiles("test")
class Phase2SecurityHardeningIntegrationTest {

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private AuthUserRepository authUserRepository;

	@Autowired
	private PasswordResetTokenRepository passwordResetTokenRepository;

	@Autowired
	private PasswordEncoder passwordEncoder;

	private MockMvc mockMvc;

	@BeforeEach
	void setUp() {
		mockMvc = MockMvcBuilders.webAppContextSetup(context)
				.apply(springSecurity())
				.build();
		passwordResetTokenRepository.deleteAll();
		authUserRepository.deleteAll();
	}

	@Test
	void disabledAccountCannotResetPasswordWithPreviouslyIssuedToken() throws Exception {
		String email = "disabled.reset." + System.nanoTime() + "@circleup.test";
		String originalPassword = "OriginalPassword123!";
		AuthUser user = new AuthUser(email, passwordEncoder.encode(originalPassword), PlatformRole.ROLE_USER);
		user = authUserRepository.saveAndFlush(user);

		String rawToken = "disabled-reset-token-" + System.nanoTime();
		passwordResetTokenRepository.saveAndFlush(new PasswordResetToken(
				user,
				EmailVerificationService.sha256Hex(rawToken),
				Instant.now().plusSeconds(600),
				Instant.now()
		));

		// Disable user after token issuance
		user.setEnabled(false);
		authUserRepository.saveAndFlush(user);

		mockMvc.perform(post("/api/auth/reset-password")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"token":"%s","newPassword":"NewPassword456!"}
								""".formatted(rawToken)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_RESET_TOKEN"));

		AuthUser reloaded = authUserRepository.findById(user.getId()).orElseThrow();
		assertThat(passwordEncoder.matches(originalPassword, reloaded.getPasswordHash())).isTrue();
	}

	@Test
	void originValidationRejectsMissingWhenRequiredAndMalformedReferer() {
		RefreshTokenProperties props = new RefreshTokenProperties();
		props.setAllowedOrigins(List.of("https://app.circleup.example"));
		props.setRequireOriginHeader(true);
		RefreshTokenCookieSupport support = new RefreshTokenCookieSupport(props);

		MockHttpServletRequest missing = new MockHttpServletRequest("POST", "/api/auth/refresh");
		assertThatThrownBy(() -> support.assertAllowedOrigin(missing))
				.isInstanceOf(ForbiddenOriginException.class);

		MockHttpServletRequest malformedReferer = new MockHttpServletRequest("POST", "/api/auth/refresh");
		malformedReferer.addHeader(HttpHeaders.REFERER, "://not-a-valid-uri");
		assertThatThrownBy(() -> support.assertAllowedOrigin(malformedReferer))
				.isInstanceOf(ForbiddenOriginException.class);

		MockHttpServletRequest wrongOrigin = new MockHttpServletRequest("POST", "/api/auth/refresh");
		wrongOrigin.addHeader(HttpHeaders.ORIGIN, "https://evil.example");
		assertThatThrownBy(() -> support.assertAllowedOrigin(wrongOrigin))
				.isInstanceOf(ForbiddenOriginException.class);

		MockHttpServletRequest validOrigin = new MockHttpServletRequest("POST", "/api/auth/refresh");
		validOrigin.addHeader(HttpHeaders.ORIGIN, "https://app.circleup.example");
		assertThatCode(() -> support.assertAllowedOrigin(validOrigin)).doesNotThrowAnyException();
	}

	@Test
	void rateLimitFilterCoversNewEndpointsMasksIpInLogsAndFailsClosedOnRedisOutage() throws Exception {
		RateLimitProperties props = new RateLimitProperties();
		props.setVerifyEmail(new RateLimitProperties.EndpointLimit(1, java.time.Duration.ofMinutes(5)));
		props.setResetPassword(new RateLimitProperties.EndpointLimit(1, java.time.Duration.ofMinutes(5)));
		props.setChangePassword(new RateLimitProperties.EndpointLimit(1, java.time.Duration.ofMinutes(5)));
		props.setAdmin(new RateLimitProperties.EndpointLimit(1, java.time.Duration.ofMinutes(1)));

		RateLimiter limiter = mock(RateLimiter.class);
		AuthAuditService auditService = mock(AuthAuditService.class);
		ClientIpResolver ipResolver = new ClientIpResolver(props);
		ApiErrorResponseFactory factory = new ApiErrorResponseFactory(new ObjectMapper());
		AuthRateLimitFilter filter = new AuthRateLimitFilter(props, limiter, ipResolver, factory, auditService);

		Logger filterLogger = (Logger) LoggerFactory.getLogger(AuthRateLimitFilter.class);
		ListAppender<ILoggingEvent> appender = new ListAppender<>();
		appender.start();
		filterLogger.addAppender(appender);

		try {
			when(limiter.tryAcquire(anyString(), anyString(), anyInt(), any()))
					.thenReturn(RateLimiter.RateLimitDecision.rejected(42));

			for (String[] target : List.of(
					new String[]{"POST", "/api/auth/verify-email"},
					new String[]{"POST", "/api/auth/reset-password"},
					new String[]{"POST", "/api/auth/change-password"},
					new String[]{"GET", "/api/admin/users"}
			)) {
				MockHttpServletRequest req = new MockHttpServletRequest(target[0], target[1]);
				req.setRemoteAddr("203.0.113.55");
				MockHttpServletResponse res = new MockHttpServletResponse();
				filter.doFilter(req, res, new MockFilterChain());

				assertThat(res.getStatus()).isEqualTo(429);
				assertThat(res.getHeader(HttpHeaders.RETRY_AFTER)).isEqualTo("42");
			}

			assertThat(appender.list).hasSize(4);
			assertThat(appender.list)
					.allSatisfy(event -> {
						assertThat(event.getFormattedMessage()).contains("clientIpHash=");
						assertThat(event.getFormattedMessage()).doesNotContain("203.0.113.55");
					});

			// Redis outage fails closed with 503
			when(limiter.tryAcquire(anyString(), anyString(), anyInt(), any()))
					.thenThrow(new RateLimitServiceUnavailableException("Rate limiter unavailable"));
			MockHttpServletRequest outageReq = new MockHttpServletRequest("GET", "/api/admin/users");
			outageReq.setRemoteAddr("203.0.113.55");
			MockHttpServletResponse outageRes = new MockHttpServletResponse();
			filter.doFilter(outageReq, outageRes, new MockFilterChain());
			assertThat(outageRes.getStatus()).isEqualTo(503);
		} finally {
			filterLogger.detachAppender(appender);
		}
	}
}
