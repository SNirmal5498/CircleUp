package com.circleup.expense.security;

import com.circleup.expense.config.JwtProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jws;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.JwtParser;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Validates incoming HS256 JWT access tokens issued by Auth Service.
 * Expense Service is validation-only and never generates JWTs.
 */
@Service
public class JwtValidationService {

	public static final String CLAIM_ROLES = "roles";
	public static final String CLAIM_TOKEN_TYPE = "tokenType";
	public static final String CLAIM_TOKEN_VERSION = "ver";
	public static final String TOKEN_TYPE_ACCESS = "ACCESS";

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
	 * Validates HS256 signature, expiration, issuer, tokenType == "ACCESS", and non-blank subject.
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
			throw new IllegalArgumentException("JWT subject (sub) must not be blank.");
		}
		return claims;
	}

	/**
	 * Extracts the non-blank subject claim from validated JWT claims.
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
	 * Parses and returns the authenticated user's UUID from the subject claim.
	 */
	public UUID extractUserId(Claims claims) {
		String subject = extractSubject(claims);
		try {
			return UUID.fromString(subject.trim());
		} catch (IllegalArgumentException ex) {
			throw new IllegalArgumentException("JWT subject (sub) must be a valid UUID.", ex);
		}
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
	 * Extracts the per-user token version ("ver") claim, or returns null if missing or invalid.
	 */
	public static Long extractTokenVersion(Claims claims) {
		if (claims == null) {
			return null;
		}
		Object raw = claims.get(CLAIM_TOKEN_VERSION);
		if (raw instanceof Integer || raw instanceof Long || raw instanceof Short || raw instanceof Byte) {
			long version = ((Number) raw).longValue();
			return version >= 0 ? version : null;
		}
		if (raw instanceof BigInteger bigInt) {
			if (bigInt.signum() < 0 || bigInt.compareTo(BigInteger.valueOf(Long.MAX_VALUE)) > 0) {
				return null;
			}
			return bigInt.longValueExact();
		}
		return null;
	}

	/**
	 * Returns true only when signature, expiration, issuer, tokenType, UUID subject, and ver claim are valid.
	 */
	public boolean isTokenValid(String token) {
		if (token == null || token.isBlank()) {
			return false;
		}
		try {
			Claims claims = parseAndValidateToken(token);
			extractUserId(claims);
			return extractTokenVersion(claims) != null;
		} catch (JwtException | IllegalArgumentException ex) {
			return false;
		}
	}

	private JwtParser buildParser() {
		// CircleUp issues uncompressed signed access tokens. Disable JWT decompression.
		return Jwts.parser()
				.zip().clear().and()
				.verifyWith(verificationKey)
				.requireIssuer(jwtProperties.getIssuer())
				.require(CLAIM_TOKEN_TYPE, TOKEN_TYPE_ACCESS)
				.clock(() -> Date.from(clock.instant()))
				.build();
	}
}
