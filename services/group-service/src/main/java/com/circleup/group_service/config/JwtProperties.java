package com.circleup.group_service.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.nio.charset.StandardCharsets;

/**
 * Validation-only JWT configuration matching Auth Service's HS256 token contract.
 */
@ConfigurationProperties(prefix = "circleup.jwt")
public class JwtProperties {

	private static final int MIN_SECRET_BYTES = 32;

	private String secret = "";
	private String issuer = "circleup-auth-service";
	private Revocation revocation = new Revocation();

	public void validate() {
		if (secret == null || secret.isBlank()) {
			throw new IllegalStateException("CIRCLEUP_JWT_SECRET must be configured.");
		}
		if (secret.getBytes(StandardCharsets.UTF_8).length < MIN_SECRET_BYTES) {
			throw new IllegalStateException(
					"CIRCLEUP_JWT_SECRET must be at least " + MIN_SECRET_BYTES + " UTF-8 bytes."
			);
		}
		if (issuer == null || issuer.isBlank()) {
			throw new IllegalStateException("JWT_ISSUER must not be blank.");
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
}
