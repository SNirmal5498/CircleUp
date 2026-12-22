package com.circleup.media.config;

import jakarta.annotation.PostConstruct;
import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.nio.charset.StandardCharsets;

/**
 * Externalized JWT validation properties for Media Service.
 * Secrets must be provided via environment configuration as raw UTF-8 bytes (minimum 32 bytes for HS256).
 */
@Validated
@ConfigurationProperties(prefix = "circleup.jwt")
public class JwtProperties {

	/**
	 * Minimum key size in bytes for HMAC-SHA256 (256 bits) per RFC 7518.
	 */
	public static final int MIN_SECRET_BYTES = 32;

	@NotBlank(message = "JWT signing secret (CIRCLEUP_JWT_SECRET) must not be blank")
	private String secret;

	@NotBlank(message = "JWT issuer must not be blank")
	private String issuer = "circleup-auth-service";

	private Revocation revocation = new Revocation();

	public Revocation getRevocation() {
		return revocation;
	}

	public void setRevocation(Revocation revocation) {
		this.revocation = revocation != null ? revocation : new Revocation();
	}

	public static class Revocation {
		private String keyPrefix = "circleup:auth";

		public String getKeyPrefix() {
			return keyPrefix;
		}

		public void setKeyPrefix(String keyPrefix) {
			this.keyPrefix = keyPrefix;
		}
	}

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

	/**
	 * Validates secret strength and issuer configuration at startup.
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
	}
}
