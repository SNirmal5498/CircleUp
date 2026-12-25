package com.circleup.event.security;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.JWSSigner;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;

public final class TestJwtHelper {

	private TestJwtHelper() {
	}

	public static String buildToken(
			String secret,
			String issuer,
			String subject,
			String tokenType,
			List<String> roles,
			Long tokenVersion,
			Instant issuedAt,
			Instant expiresAt
	) {
		return buildToken(secret, issuer, subject, tokenType, roles, tokenVersion, issuedAt, null, expiresAt, JWSAlgorithm.HS256);
	}

	public static String buildToken(
			String secret,
			String issuer,
			String subject,
			String tokenType,
			List<String> roles,
			Long tokenVersion,
			Instant issuedAt,
			Instant notBefore,
			Instant expiresAt,
			JWSAlgorithm algorithm
	) {
		try {
			JWTClaimsSet.Builder builder = new JWTClaimsSet.Builder()
					.jwtID(UUID.randomUUID().toString())
					.issuer(issuer)
					.subject(subject)
					.claim("tokenType", tokenType)
					.claim("roles", roles)
					.issueTime(issuedAt != null ? Date.from(issuedAt) : null)
					.notBeforeTime(notBefore != null ? Date.from(notBefore) : null)
					.expirationTime(expiresAt != null ? Date.from(expiresAt) : null);

			if (tokenVersion != null) {
				builder.claim("ver", tokenVersion);
			}

			SignedJWT signedJwt = new SignedJWT(new JWSHeader(algorithm), builder.build());
			JWSSigner signer = new MACSigner(secret.getBytes(StandardCharsets.UTF_8));
			signedJwt.sign(signer);
			return signedJwt.serialize();
		} catch (JOSEException ex) {
			throw new IllegalStateException("Failed to sign test JWT", ex);
		}
	}
}
