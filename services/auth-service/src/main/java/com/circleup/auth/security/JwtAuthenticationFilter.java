package com.circleup.auth.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.lang.NonNull;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Collections;
import java.util.List;

/**
 * Extracts and validates Bearer JWT access tokens on incoming requests without logging token material.
 */
@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

	public static final String AUTH_ERROR_CODE_ATTRIBUTE = "circleup.auth.error_code";
	public static final String ERROR_CODE_UNAUTHORIZED = "UNAUTHORIZED";
	public static final String ERROR_CODE_TOKEN_EXPIRED = "TOKEN_EXPIRED";
	public static final String ERROR_CODE_INVALID_TOKEN = "INVALID_TOKEN";

	private static final Logger log = LoggerFactory.getLogger(JwtAuthenticationFilter.class);
	private static final String BEARER_PREFIX = "Bearer ";

	private final JwtService jwtService;

	public JwtAuthenticationFilter(JwtService jwtService) {
		this.jwtService = jwtService;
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
			Claims claims = jwtService.parseAndValidateToken(token);
			String subject = claims.getSubject();

			if (subject != null && !subject.isBlank()
					&& SecurityContextHolder.getContext().getAuthentication() == null) {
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
		} catch (ExpiredJwtException ex) {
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

	private List<SimpleGrantedAuthority> extractAuthorities(Claims claims) {
		Object rawRoles = claims.get("roles");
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
