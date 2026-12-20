package com.circleup.auth.security;

import com.circleup.auth.config.RateLimitProperties;
import com.circleup.auth.config.RefreshTokenProperties;
import com.circleup.auth.exception.ForbiddenOriginException;
import com.circleup.auth.exception.InvalidRefreshTokenException;
import com.circleup.auth.exception.RefreshTokenServiceUnavailableException;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataRetrievalFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.mock.web.MockHttpServletRequest;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RefreshTokenSecurityUnitTest {

	@Test
	void cookieSupportEnforcesSecureHttpOnlySameSiteLaxAndPath() {
		RefreshTokenProperties props = new RefreshTokenProperties();
		props.setCookieSecure(true);
		props.setCookieName("circleup_refresh_token");
		props.setCookieSameSite("Lax");
		props.setCookiePath("/api/auth");

		RefreshTokenCookieSupport support = new RefreshTokenCookieSupport(props);

		ResponseCookie issued = support.buildRefreshCookie("opaque-token-value", Duration.ofDays(7));
		assertThat(issued.toString())
				.contains("circleup_refresh_token=opaque-token-value")
				.contains("HttpOnly")
				.contains("Secure")
				.contains("SameSite=Lax")
				.contains("Path=/api/auth")
				.contains("Max-Age=604800");

		ResponseCookie cleared = support.buildClearCookie();
		assertThat(cleared.toString())
				.contains("circleup_refresh_token=")
				.contains("HttpOnly")
				.contains("Secure")
				.contains("SameSite=Lax")
				.contains("Path=/api/auth")
				.contains("Max-Age=0");
	}

	@Test
	void originGuardValidatesOriginAndRefererHeaders() {
		RefreshTokenProperties props = new RefreshTokenProperties();
		props.setAllowedOrigins(List.of("http://localhost:5173", "https://app.circleup.example"));
		RefreshTokenCookieSupport support = new RefreshTokenCookieSupport(props);

		MockHttpServletRequest allowedOrigin = new MockHttpServletRequest();
		allowedOrigin.addHeader(HttpHeaders.ORIGIN, "https://app.circleup.example/");
		support.assertAllowedOrigin(allowedOrigin);

		MockHttpServletRequest allowedReferer = new MockHttpServletRequest();
		allowedReferer.addHeader(HttpHeaders.REFERER, "http://localhost:5173/workspace?tab=1");
		support.assertAllowedOrigin(allowedReferer);

		MockHttpServletRequest badOrigin = new MockHttpServletRequest();
		badOrigin.addHeader(HttpHeaders.ORIGIN, "https://evil.example");
		assertThatThrownBy(() -> support.assertAllowedOrigin(badOrigin))
				.isInstanceOf(ForbiddenOriginException.class);

		MockHttpServletRequest badReferer = new MockHttpServletRequest();
		badReferer.addHeader(HttpHeaders.REFERER, "https://evil.example/steal");
		assertThatThrownBy(() -> support.assertAllowedOrigin(badReferer))
				.isInstanceOf(ForbiddenOriginException.class);
	}

	@Test
	@SuppressWarnings("unchecked")
	void rotateRejectsExpiredScriptResult() {
		StringRedisTemplate redisTemplate = mock(StringRedisTemplate.class);
		when(redisTemplate.execute(any(RedisScript.class), anyList(), any(), any(), any(), any()))
				.thenReturn("EXPIRED");

		RefreshTokenProperties props = new RefreshTokenProperties();
		Clock fixedClock = Clock.fixed(Instant.parse("2026-12-19T00:00:00Z"), ZoneOffset.UTC);
		RedisRefreshTokenService service = new RedisRefreshTokenService(redisTemplate, props, fixedClock);

		assertThatThrownBy(() -> service.rotate("some-expired-token"))
				.isInstanceOf(InvalidRefreshTokenException.class);
	}

	@Test
	@SuppressWarnings("unchecked")
	void redisOutageFailsClosedOnRotateRevokeAndDefaultIssue() {
		StringRedisTemplate redisTemplate = mock(StringRedisTemplate.class);
		when(redisTemplate.execute(any(RedisScript.class), anyList(), any(Object[].class)))
				.thenThrow(new DataRetrievalFailureException("Redis unreachable"));

		RefreshTokenProperties props = new RefreshTokenProperties();
		RateLimitProperties failClosed = new RateLimitProperties();
		failClosed.setFailurePolicy(RateLimitProperties.FailurePolicy.FAIL_CLOSED);

		RedisRefreshTokenService closedService =
				new RedisRefreshTokenService(redisTemplate, props, failClosed, Clock.systemUTC());

		assertThatThrownBy(() -> closedService.issue(UUID.randomUUID()))
				.isInstanceOf(RefreshTokenServiceUnavailableException.class);
		assertThatThrownBy(() -> closedService.rotate("opaque-token"))
				.isInstanceOf(RefreshTokenServiceUnavailableException.class);
		assertThatThrownBy(() -> closedService.revokeByRawToken("opaque-token"))
				.isInstanceOf(RefreshTokenServiceUnavailableException.class);
		assertThatThrownBy(() -> closedService.revokeFamily(UUID.randomUUID().toString()))
				.isInstanceOf(RefreshTokenServiceUnavailableException.class);

		// Even when rate-limit policy is FAIL_OPEN, rotate and revoke remain strictly FAIL_CLOSED.
		RateLimitProperties failOpen = new RateLimitProperties();
		failOpen.setFailurePolicy(RateLimitProperties.FailurePolicy.FAIL_OPEN);
		RedisRefreshTokenService openService =
				new RedisRefreshTokenService(redisTemplate, props, failOpen, Clock.systemUTC());

		assertThat(openService.issue(UUID.randomUUID())).isNull();
		assertThatThrownBy(() -> openService.rotate("opaque-token"))
				.isInstanceOf(RefreshTokenServiceUnavailableException.class);
		assertThatThrownBy(() -> openService.revokeByRawToken("opaque-token"))
				.isInstanceOf(RefreshTokenServiceUnavailableException.class);
	}
}
