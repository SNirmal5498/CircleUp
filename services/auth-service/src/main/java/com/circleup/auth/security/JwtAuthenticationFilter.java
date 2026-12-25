package com.circleup.auth.security;

import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.jspecify.annotations.NonNull;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * Extracts and validates Bearer JWT access tokens on incoming requests without logging token material.
 */
@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

	public static final String AUTH_ERROR_CODE_ATTRIBUTE = "circleup.auth.error_code";
	public static final String ERROR_CODE_UNAUTHORIZED = "UNAUTHORIZED";
	public static final String ERROR_CODE_TOKEN_EXPIRED = "TOKEN_EXPIRED";
	public static final String ERROR_CODE_INVALID_TOKEN = "INVALID_TOKEN";
	public static final String ERROR_CODE_TOKEN_REVOKED = "TOKEN_REVOKED";
	public static final String ERROR_CODE_REVOCATION_UNAVAILABLE = "AUTH_REVOCATION_UNAVAILABLE";

	private static final Logger log = LoggerFactory.getLogger(JwtAuthenticationFilter.class);
	private static final String BEARER_PREFIX = "Bearer ";

	private final JwtService jwtService;
	private final AccessTokenVersionStore tokenVersionStore;

	public JwtAuthenticationFilter(JwtService jwtService) {
		this(jwtService, null);
	}

	@Autowired
	public JwtAuthenticationFilter(JwtService jwtService, AccessTokenVersionStore tokenVersionStore) {
		this.jwtService = jwtService;
		this.tokenVersionStore = tokenVersionStore;
	}

	@Override
	protected void doFilterInternal(
			@NonNull HttpServletRequest request,
			@NonNull HttpServletResponse response,
			@NonNull FilterChain filterChain
	) throws ServletException, IOException {
		String authHeader = request.getHeader(HttpHeaders.AUTHORIZATION);
		if (authHeader == null || !authHeader.startsWith(BEARER_PREFIX)) {
			filterChain.doFilter(request, response);
			return;
		}

		String token = authHeader.substring(BEARER_PREFIX.length()).trim();
		if (token.isEmpty()) {
			SecurityContextHolder.clearContext();
			request.setAttribute(AUTH_ERROR_CODE_ATTRIBUTE, ERROR_CODE_INVALID_TOKEN);
			log.debug("Rejected empty Bearer token");
			filterChain.doFilter(request, response);
			return;
		}

		try {
			Jwt claims = jwtService.parseAndValidateToken(token);
			String subject = claims.getSubject();

			if (subject != null && !subject.isBlank()
					&& SecurityContextHolder.getContext().getAuthentication() == null) {
				if (!isTokenVersionValid(subject, claims, request)) {
					SecurityContextHolder.clearContext();
					filterChain.doFilter(request, response);
					return;
				}
				List<SimpleGrantedAuthority> authorities = extractAuthorities(claims);
				UsernamePasswordAuthenticationToken authentication =
						new UsernamePasswordAuthenticationToken(subject, null, authorities);
				authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
				SecurityContextHolder.getContext().setAuthentication(authentication);
			} else if (subject == null || subject.isBlank()) {
				SecurityContextHolder.clearContext();
				request.setAttribute(AUTH_ERROR_CODE_ATTRIBUTE, ERROR_CODE_INVALID_TOKEN);
				log.debug("Rejected JWT token missing subject claim");
			}
		} catch (JwtService.ExpiredTokenException ex) {
			SecurityContextHolder.clearContext();
			request.setAttribute(AUTH_ERROR_CODE_ATTRIBUTE, ERROR_CODE_TOKEN_EXPIRED);
			log.debug("Rejected expired JWT token");
		} catch (JwtException | IllegalArgumentException ex) {
			// Invalid tokens leave SecurityContext empty so SecurityFilterChain enforces 401.
			SecurityContextHolder.clearContext();
			request.setAttribute(AUTH_ERROR_CODE_ATTRIBUTE, ERROR_CODE_INVALID_TOKEN);
			log.debug("Rejected invalid JWT token ({})", ex.getClass().getSimpleName());
		}

		filterChain.doFilter(request, response);
	}

	private boolean isTokenVersionValid(String subject, Jwt claims, HttpServletRequest request) {
		if (tokenVersionStore == null) {
			return true;
		}
		UUID userId;
		try {
			userId = UUID.fromString(subject);
		} catch (IllegalArgumentException ex) {
			request.setAttribute(AUTH_ERROR_CODE_ATTRIBUTE, ERROR_CODE_INVALID_TOKEN);
			log.debug("Rejected JWT token with non-UUID subject");
			return false;
		}
		Long tokenVersion = JwtService.extractTokenVersion(claims);
		if (tokenVersion == null) {
			request.setAttribute(AUTH_ERROR_CODE_ATTRIBUTE, ERROR_CODE_INVALID_TOKEN);
			log.debug("Rejected JWT token missing token version claim");
			return false;
		}
		AccessTokenVersionStore.ValidationStatus status = tokenVersionStore.validateTokenVersion(userId, tokenVersion);
		if (status == AccessTokenVersionStore.ValidationStatus.VALID) {
			return true;
		}
		if (status == AccessTokenVersionStore.ValidationStatus.UNAVAILABLE) {
			request.setAttribute(AUTH_ERROR_CODE_ATTRIBUTE, ERROR_CODE_REVOCATION_UNAVAILABLE);
			log.warn("Rejected JWT request because token revocation store is unavailable");
			return false;
		}
		request.setAttribute(AUTH_ERROR_CODE_ATTRIBUTE, ERROR_CODE_TOKEN_REVOKED);
		log.debug("Rejected revoked JWT token");
		return false;
	}

	private List<SimpleGrantedAuthority> extractAuthorities(Jwt claims) {
		Object rawRoles = claims.getClaim("roles");
		if (!(rawRoles instanceof List<?> roleList)) {
			return Collections.emptyList();
		}
		return roleList.stream()
				.filter(String.class::isInstance)
				.map(String.class::cast)
				.filter(role -> !role.isBlank())
				.map(SimpleGrantedAuthority::new)
				.toList();
	}
}
