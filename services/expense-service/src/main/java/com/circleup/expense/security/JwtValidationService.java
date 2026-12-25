package com.circleup.expense.security;

import com.circleup.expense.config.JwtProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.Collections;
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
	private final JwtDecoder decoder;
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
		SecretKey key = new SecretKeySpec(jwtProperties.getSecret().getBytes(StandardCharsets.UTF_8), "HmacSHA256");
		NimbusJwtDecoder nimbusDecoder = NimbusJwtDecoder.withSecretKey(key)
				.macAlgorithm(MacAlgorithm.HS256)
				.build();
		nimbusDecoder.setJwtValidator(this::validateClaims);
		this.decoder = nimbusDecoder;
	}

	/**
	 * Validates HS256 signature, expiration, issuer, tokenType == "ACCESS", and non-blank subject.
	 */
	public Jwt parseAndValidateToken(String token) {
		if (token == null || token.isBlank()) {
			throw new IllegalArgumentException("JWT token must not be blank.");
		}
		return decoder.decode(token);
	}

	/**
	 * Extracts the non-blank subject claim from validated JWT claims.
	 */
	public String extractSubject(Jwt claims) {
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
	public UUID extractUserId(Jwt claims) {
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
	public List<String> extractRoles(Jwt claims) {
		Objects.requireNonNull(claims, "claims must not be null");
		Object rawRoles = claims.getClaim(CLAIM_ROLES);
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
	public static Long extractTokenVersion(Jwt claims) {
		if (claims == null) {
			return null;
		}
		Object raw = claims.getClaim(CLAIM_TOKEN_VERSION);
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
			Jwt claims = parseAndValidateToken(token);
			extractUserId(claims);
			return extractTokenVersion(claims) != null;
		} catch (JwtException | IllegalArgumentException ex) {
			return false;
		}
	}

	private OAuth2TokenValidatorResult validateClaims(Jwt jwt) {
		if (jwt.getHeaders().containsKey("zip")) {
			throw new BadJwtException("Compressed JWTs are not supported.");
		}
		Instant expiration = jwt.getExpiresAt();
		if (expiration == null) {
			throw new BadJwtException("JWT expiration (exp) claim is required.");
		}
		Instant now = clock.instant();
		if (!now.isBefore(expiration)) {
			throw new ExpiredTokenException();
		}
		Instant notBefore = jwt.getNotBefore();
		if (notBefore != null && now.isBefore(notBefore)) {
			throw new BadJwtException("JWT is not valid yet.");
		}
		if (!jwtProperties.getIssuer().equals(jwt.getClaims().get("iss"))) {
			throw new BadJwtException("JWT issuer is invalid.");
		}
		if (!TOKEN_TYPE_ACCESS.equals(jwt.getClaim(CLAIM_TOKEN_TYPE))) {
			throw new BadJwtException("JWT tokenType is invalid.");
		}
		String subject = jwt.getSubject();
		if (subject == null || subject.isBlank()) {
			throw new IllegalArgumentException("JWT subject (sub) must not be blank.");
		}
		return OAuth2TokenValidatorResult.success();
	}

	static final class ExpiredTokenException extends BadJwtException {
		ExpiredTokenException() {
			super("JWT has expired.");
		}
	}
}
