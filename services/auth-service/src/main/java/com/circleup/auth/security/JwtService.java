package com.circleup.auth.security;

import com.circleup.auth.config.JwtProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jws;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.JwtParser;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Generates and validates signed JWT access tokens for Auth Service.
 */
@Service
public class JwtService {

	private static final String CLAIM_ROLES = "roles";
	private static final String CLAIM_TOKEN_TYPE = "tokenType";
	private static final String CLAIM_TOKEN_VERSION = "ver";
	private static final String TOKEN_TYPE_ACCESS = "ACCESS";

	private final JwtProperties jwtProperties;
	private final SecretKey signingKey;
	private final Clock clock;

	@Autowired
	public JwtService(JwtProperties jwtProperties) {
		this(jwtProperties, Clock.systemUTC());
	}

	/**
	 * Package/test-accessible constructor allowing deterministic clock injection.
	 */
	public JwtService(JwtProperties jwtProperties, Clock clock) {
		this.jwtProperties = Objects.requireNonNull(jwtProperties, "jwtProperties must not be null");
		this.clock = Objects.requireNonNull(clock, "clock must not be null");
		this.jwtProperties.validate();
		this.signingKey = Keys.hmacShaKeyFor(jwtProperties.getSecret().getBytes(StandardCharsets.UTF_8));
	}

	/**
	 * Generates a signed access token for the given subject with no roles.
	 */
	public String generateAccessToken(String subject) {
		return generateAccessToken(subject, Collections.emptyList());
	}

	/**
	 * Generates a signed access token containing only non-sensitive identity/authorization claims.
	 */
	public String generateAccessToken(String subject, List<String> roles) {
		return generateAccessToken(subject, roles, 0L);
	}

	/**
	 * Generates a signed access token carrying the user's current security token version for instant revocation.
	 */
	public String generateAccessToken(String subject, List<String> roles, long tokenVersion) {
		if (subject == null || subject.isBlank()) {
			throw new IllegalArgumentException("Token subject must not be blank.");
		}

		List<String> normalizedRoles = roles == null ? Collections.emptyList() : List.copyOf(roles);
		Instant issuedAt = clock.instant();
		Instant expiresAt = issuedAt.plus(jwtProperties.getAccessTokenExpiration());

		return Jwts.builder()
				.id(UUID.randomUUID().toString())
				.issuer(jwtProperties.getIssuer())
				.subject(subject)
				.claim(CLAIM_TOKEN_TYPE, TOKEN_TYPE_ACCESS)
				.claim(CLAIM_ROLES, normalizedRoles)
				.claim(CLAIM_TOKEN_VERSION, tokenVersion)
				.issuedAt(Date.from(issuedAt))
				.expiration(Date.from(expiresAt))
				.signWith(signingKey, Jwts.SIG.HS256)
				.compact();
	}

	/**
	 * Validates the token signature, expiration, issuer, token type, and non-blank subject, returning parsed claims.
	 */
	public Claims parseAndValidateToken(String token) {
		if (token == null || token.isBlank()) {
			throw new IllegalArgumentException("JWT token must not be blank.");
		}
		Jws<Claims> jws = buildParser().parseSignedClaims(token);
		String algorithm = jws.getHeader() != null ? jws.getHeader().getAlgorithm() : null;
		if (!"HS256".equals(algorithm)) {
			throw new JwtException("Unsupported JWT signing algorithm.");
		}
		Claims claims = jws.getPayload();
		if (claims.getExpiration() == null) {
			throw new JwtException("JWT expiration (exp) claim is required.");
		}
		String subject = claims.getSubject();
		if (subject == null || subject.isBlank()) {
			throw new IllegalArgumentException("JWT token subject must not be blank.");
		}
		return claims;
	}

	/**
	 * Extracts the subject (username/user ID) from a validated token.
	 */
	public String extractSubject(String token) {
		return parseAndValidateToken(token).getSubject();
	}

	/**
	 * Extracts platform role names from a validated token.
	 */
	public List<String> extractRoles(String token) {
		Claims claims = parseAndValidateToken(token);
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
	 * Extracts the per-user token version claim from parsed JWT claims, or null if missing/invalid.
	 */
	public static Long extractTokenVersion(Claims claims) {
		if (claims == null) {
			return null;
		}
		Object raw = claims.get(CLAIM_TOKEN_VERSION);
		if (raw instanceof Number number) {
			long version = number.longValue();
			return version >= 0 ? version : null;
		}
		return null;
	}

	/**
	 * Extracts the expiration timestamp from a validated token.
	 */
	public Instant extractExpiration(String token) {
		Date expiration = parseAndValidateToken(token).getExpiration();
		return expiration != null ? expiration.toInstant() : null;
	}

	/**
	 * Returns true only when signature, expiration, issuer, and tokenType are all valid.
	 */
	public boolean isTokenValid(String token) {
		if (token == null || token.isBlank()) {
			return false;
		}
		try {
			Claims claims = parseAndValidateToken(token);
			return claims.getSubject() != null && !claims.getSubject().isBlank();
		} catch (JwtException | IllegalArgumentException ex) {
			return false;
		}
	}

	private JwtParser buildParser() {
		// CircleUp issues uncompressed signed access tokens. Disable JWT decompression.
		return Jwts.parser()
				.zip().clear().and()
				.verifyWith(signingKey)
				.requireIssuer(jwtProperties.getIssuer())
				.require(CLAIM_TOKEN_TYPE, TOKEN_TYPE_ACCESS)
				.clock(() -> Date.from(clock.instant()))
				.build();
	}
}
