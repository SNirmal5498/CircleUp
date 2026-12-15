package com.circleup.auth.config;

import jakarta.annotation.PostConstruct;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.nio.charset.StandardCharsets;
import java.time.Duration;

/**
 * Externalized JWT configuration properties for Auth Service.
 * Signing secrets must come from environment configuration and meet HS256 minimum length.
 */
@Validated
@ConfigurationProperties(prefix = "circleup.jwt")
public class JwtProperties {

	/**
	 * Minimum key size in bytes for HMAC-SHA256 (256 bits) per RFC 7518.
	 */
	public static final int MIN_SECRET_BYTES = 32;

	@NotBlank(message = "JWT signing secret (JWT_SECRET) must not be blank")
	private String secret;

	@NotBlank(message = "JWT issuer must not be blank")
	private String issuer = "circleup-auth-service";

	@NotNull(message = "JWT access token expiration must not be null")
	private Duration accessTokenExpiration = Duration.ofMinutes(15);

	public String getSecret() {
		return secret;
	}

	public void setSecret(String secret) {
		this.secret = secret;
	}

	public String getIssuer() {
		return issuer;
	}

	public void setIssuer(String issuer) {
		this.issuer = issuer;
	}

	public Duration getAccessTokenExpiration() {
		return accessTokenExpiration;
	}

	public void setAccessTokenExpiration(Duration accessTokenExpiration) {
		this.accessTokenExpiration = accessTokenExpiration;
	}

	/**
	 * Validates secret strength and expiration bounds on startup and in standalone unit usage.
	 */
	@PostConstruct
	public void validate() {
		if (secret == null || secret.isBlank()) {
			throw new IllegalStateException("JWT signing secret must not be blank.");
		}
		if (secret.getBytes(StandardCharsets.UTF_8).length < MIN_SECRET_BYTES) {
			throw new IllegalStateException(
					"JWT signing secret must be at least " + MIN_SECRET_BYTES + " bytes (256 bits) for HS256."
			);
		}
		if (issuer == null || issuer.isBlank()) {
			throw new IllegalStateException("JWT issuer must not be blank.");
		}
		if (accessTokenExpiration == null || accessTokenExpiration.isZero() || accessTokenExpiration.isNegative()) {
			throw new IllegalStateException("JWT access token expiration must be a positive duration.");
		}
	}
}
