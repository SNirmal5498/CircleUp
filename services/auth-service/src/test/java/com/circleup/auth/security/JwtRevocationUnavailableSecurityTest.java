package com.circleup.auth.security;

import com.circleup.auth.config.JwtProperties;
import com.circleup.auth.exception.ApiErrorResponseFactory;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Verifies fail-closed HTTP 503 behavior when the Redis token-version store is unavailable.
 */
class JwtRevocationUnavailableSecurityTest {

	@Test
	void returns503AuthRevocationUnavailableAndDoesNotAuthenticateWhenStoreIsDown() throws Exception {
		JwtProperties jwtProperties = new JwtProperties();
		jwtProperties.setSecret("isolated-test-jwt-secret-key-at-least-32-bytes-long");
		jwtProperties.setIssuer("circleup-auth-service");
		jwtProperties.setAccessTokenExpiration(Duration.ofMinutes(15));

		JwtService jwtService = new JwtService(jwtProperties);
		UUID userId = UUID.randomUUID();
		String accessToken = jwtService.generateAccessToken(userId.toString(), List.of("ROLE_USER"), 0L);

		AccessTokenVersionStore unavailableStore = mock(AccessTokenVersionStore.class);
		when(unavailableStore.validateTokenVersion(eq(userId), anyLong()))
				.thenReturn(AccessTokenVersionStore.ValidationStatus.UNAVAILABLE);

		JwtAuthenticationFilter filter = new JwtAuthenticationFilter(jwtService, unavailableStore);
		MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/auth/me");
		request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken);
		MockHttpServletResponse response = new MockHttpServletResponse();

		final boolean[] wasAuthenticatedInChain = {true};
		FilterChain chain = (req, res) ->
				wasAuthenticatedInChain[0] = SecurityContextHolder.getContext().getAuthentication() != null;

		try {
			filter.doFilter(request, response, chain);
			assertThat(wasAuthenticatedInChain[0]).isFalse();
			assertThat(request.getAttribute(JwtAuthenticationFilter.AUTH_ERROR_CODE_ATTRIBUTE))
					.isEqualTo(JwtAuthenticationFilter.ERROR_CODE_REVOCATION_UNAVAILABLE);

			ApiErrorResponseFactory errorFactory = new ApiErrorResponseFactory(new ObjectMapper());
			SecurityAuthenticationEntryPoint entryPoint = new SecurityAuthenticationEntryPoint(errorFactory);
			entryPoint.commence(request, response, new InsufficientAuthenticationException("Authentication required"));

			assertThat(response.getStatus()).isEqualTo(503);
			assertThat(response.getContentAsString())
					.contains("\"status\":503")
					.contains("\"code\":\"AUTH_REVOCATION_UNAVAILABLE\"");
		} finally {
			SecurityContextHolder.clearContext();
		}
	}
}
