package com.circleup.user_service.security;

import java.nio.charset.StandardCharsets;
import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Strongly-typed JWT configuration bound from {@code circleup.jwt.*}.
 *
 * Security rules enforced at construction time:
 * - {@code secret} is read as raw UTF-8 bytes (never Base64-decoded).
 * - {@code secret} must be present, non-blank, and at least 32 UTF-8 bytes
 *   (256 bits, the minimum required for HS256).
 * - {@code toString()} deliberately redacts {@code secret} so it can never be
 *   leaked by logging or debugging output.
 */
@ConfigurationProperties(prefix = "circleup.jwt")
public record JwtProperties(
        String secret,
        String issuer,
        String tokenType,
        String typeClaim,
        String rolesClaim,
        String versionClaim,
        Duration clockSkew
) {

    public static final int MIN_SECRET_BYTES = 32;

    public JwtProperties {
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException(
                    "CIRCLEUP_JWT_SECRET must be set and non-blank.");
        }
        int secretLengthBytes = secret.getBytes(StandardCharsets.UTF_8).length;
        if (secretLengthBytes < MIN_SECRET_BYTES) {
            throw new IllegalStateException(
                    "CIRCLEUP_JWT_SECRET must be at least " + MIN_SECRET_BYTES
                            + " UTF-8 bytes (found " + secretLengthBytes + ").");
        }
        requireNonBlank(issuer, "circleup.jwt.issuer");
        requireNonBlank(tokenType, "circleup.jwt.token-type");
        requireNonBlank(typeClaim, "circleup.jwt.type-claim");
        requireNonBlank(rolesClaim, "circleup.jwt.roles-claim");
        requireNonBlank(versionClaim, "circleup.jwt.version-claim");
        if (clockSkew == null || clockSkew.isNegative()) {
            throw new IllegalStateException(
                    "circleup.jwt.clock-skew must be non-null and non-negative.");
        }
    }

    /** Returns raw UTF-8 bytes of the signing secret (never Base64-decoded). */
    public byte[] secretBytes() {
        return secret.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    public String toString() {
        return "JwtProperties["
                + "secret=<REDACTED>, "
                + "issuer=" + issuer + ", "
                + "tokenType=" + tokenType + ", "
                + "typeClaim=" + typeClaim + ", "
                + "rolesClaim=" + rolesClaim + ", "
                + "versionClaim=" + versionClaim + ", "
                + "clockSkew=" + clockSkew
                + "]";
    }

    private static void requireNonBlank(String value, String propertyName) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(propertyName + " must be set and non-blank.");
        }
    }
}
