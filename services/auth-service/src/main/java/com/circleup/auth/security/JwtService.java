package com.circleup.auth.security;

import com.circleup.auth.config.JwtProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.Collections;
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
	private final JwtDecoder decoder;
	private final JwtEncoder encoder;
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
		SecretKey key = new SecretKeySpec(jwtProperties.getSecret().getBytes(StandardCharsets.UTF_8), "HmacSHA256");
		NimbusJwtDecoder nimbusDecoder = NimbusJwtDecoder.withSecretKey(key)
				.macAlgorithm(MacAlgorithm.HS256)
				.build();
		nimbusDecoder.setJwtValidator(this::validateClaims);
		this.decoder = nimbusDecoder;
		this.encoder = NimbusJwtEncoder.withSecretKey(key).algorithm(MacAlgorithm.HS256).build();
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

		JwtClaimsSet claims = JwtClaimsSet.builder()
				.id(UUID.randomUUID().toString())
				.issuer(jwtProperties.getIssuer())
				.subject(subject)
				.claim(CLAIM_TOKEN_TYPE, TOKEN_TYPE_ACCESS)
				.claim(CLAIM_ROLES, normalizedRoles)
				.claim(CLAIM_TOKEN_VERSION, tokenVersion)
				.issuedAt(issuedAt)
				.expiresAt(expiresAt)
				.build();
		return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
				.getTokenValue();
	}

	/**
	 * Validates the token signature, expiration, issuer, token type, and non-blank subject, returning parsed claims.
	 */
	public Jwt parseAndValidateToken(String token) {
		if (token == null || token.isBlank()) {
			throw new IllegalArgumentException("JWT token must not be blank.");
		}
		return decoder.decode(token);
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
		Jwt claims = parseAndValidateToken(token);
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
	 * Extracts the per-user token version claim from parsed JWT claims, or null if missing/invalid.
	 */
	public static Long extractTokenVersion(Jwt claims) {
		if (claims == null) {
			return null;
		}
		Object raw = claims.getClaim(CLAIM_TOKEN_VERSION);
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
		return parseAndValidateToken(token).getExpiresAt();
	}

	/**
	 * Returns true only when signature, expiration, issuer, and tokenType are all valid.
	 */
	public boolean isTokenValid(String token) {
		if (token == null || token.isBlank()) {
			return false;
		}
		try {
			Jwt claims = parseAndValidateToken(token);
			return claims.getSubject() != null && !claims.getSubject().isBlank();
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
			throw new IllegalArgumentException("JWT token subject must not be blank.");
		}
		return OAuth2TokenValidatorResult.success();
	}

	static final class ExpiredTokenException extends BadJwtException {
		ExpiredTokenException() {
			super("JWT has expired.");
		}
	}
}
