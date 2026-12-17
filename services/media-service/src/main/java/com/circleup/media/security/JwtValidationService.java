package com.circleup.media.security;

import com.circleup.media.config.JwtProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.JwtParser;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Objects;

/**
 * Validates incoming HS256 JWT access tokens issued by Auth Service.
 * Media Service is validation-only and never generates JWTs.
 */
@Service
public class JwtValidationService {

	private static final String CLAIM_ROLES = "roles";
	private static final String CLAIM_TOKEN_TYPE = "tokenType";
	private static final String TOKEN_TYPE_ACCESS = "ACCESS";

	private final JwtProperties jwtProperties;
	private final SecretKey verificationKey;
	private final Clock clock;

	@Autowired
	public JwtValidationService(JwtProperties jwtProperties) {
		this(jwtProperties, Clock.systemUTC());
	}

	/**
	 * Package/test-accessible constructor allowing deterministic clock injection.
	 */
	public JwtValidationService(JwtProperties jwtProperties, Clock clock) {
		this.jwtProperties = Objects.requireNonNull(jwtProperties, "jwtProperties must not be null");
		this.clock = Objects.requireNonNull(clock, "clock must not be null");
		this.jwtProperties.validate();
		this.verificationKey = Keys.hmacShaKeyFor(jwtProperties.getSecret().getBytes(StandardCharsets.UTF_8));
	}

	/**
	 * Validates signature, expiration, issuer, tokenType == "ACCESS", and non-blank subject.
	 */
	public Claims parseAndValidateToken(String token) {
		if (token == null || token.isBlank()) {
			throw new IllegalArgumentException("JWT token must not be blank.");
		}
		Claims claims = buildParser().parseSignedClaims(token).getPayload();
		String subject = claims.getSubject();
		if (subject == null || subject.isBlank()) {
			throw new IllegalArgumentException("JWT subject (sub) must not be blank.");
		}
		return claims;
	}

	/**
	 * Extracts the authenticated user's UUID subject from validated claims.
	 */
	public String extractSubject(Claims claims) {
		Objects.requireNonNull(claims, "claims must not be null");
		String subject = claims.getSubject();
		if (subject == null || subject.isBlank()) {
			throw new IllegalArgumentException("JWT subject (sub) must not be blank.");
		}
		return subject;
	}

	/**
	 * Extracts role strings from validated claims, preserving the ROLE_ prefix as-is.
	 */
	public List<String> extractRoles(Claims claims) {
		Objects.requireNonNull(claims, "claims must not be null");
		Object rawRoles = claims.get(CLAIM_ROLES);
		if (!(rawRoles instanceof List<?> roleList)) {
			return Collections.emptyList();
		}
		return roleList.stream()
				.filter(String.class::isInstance)
				.map(String.class::cast)
				.filter(role -> !role.isBlank())
				.toList();
	}

	/**
	 * Returns true only when signature, expiration, issuer, tokenType, and subject are all valid.
	 */
	public boolean isTokenValid(String token) {
		if (token == null || token.isBlank()) {
			return false;
		}
		try {
			parseAndValidateToken(token);
			return true;
		} catch (JwtException | IllegalArgumentException ex) {
			return false;
		}
	}

	private JwtParser buildParser() {
		return Jwts.parser()
				.verifyWith(verificationKey)
				.requireIssuer(jwtProperties.getIssuer())
				.require(CLAIM_TOKEN_TYPE, TOKEN_TYPE_ACCESS)
				.clock(() -> Date.from(clock.instant()))
				.build();
	}
}
