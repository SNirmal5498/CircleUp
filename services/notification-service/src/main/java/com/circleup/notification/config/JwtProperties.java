package com.circleup.notification.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.nio.charset.StandardCharsets;

/**
 * Validation-only JWT configuration matching CircleUp Auth Service contract.
 */
@ConfigurationProperties(prefix = "circleup.jwt")
public class JwtProperties {

	private static final int MIN_SECRET_BYTES = 32;

	private String secret = "";
	private String issuer = "circleup-auth-service";
	private Revocation revocation = new Revocation();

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
		this.revocation = revocation;
	}

	public void validate() {
		if (secret == null || secret.isBlank() || secret.getBytes(StandardCharsets.UTF_8).length < MIN_SECRET_BYTES) {
			throw new IllegalStateException("CIRCLEUP_JWT_SECRET must be at least 32 bytes for HS256 verification.");
		}
		if (issuer == null || issuer.isBlank()) {
			throw new IllegalStateException("JWT_ISSUER must not be blank.");
		}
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
