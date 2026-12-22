package com.circleup.user_service.security;

import java.math.BigInteger;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Validates all required CircleUp access-token claims beyond signature,
 * issuer, and expiration timestamp.
 *
 * Rules enforced (Auth Service JWT contract):
 * - Header {@code alg} must be {@code HS256}.
 * - {@code exp} must be present.
 * - {@code iat} must be present and not more than {@code clockSkew} in the future.
 * - {@code sub} must be a valid canonical UUID.
 * - {@code jti} must be a valid canonical UUID.
 * - Token type claim (default {@code type}) must equal {@code ACCESS}.
 * - Version claim ({@code ver}) must be a non-negative integer value.
 * - Roles claim (default {@code roles}) must be a non-empty JSON array
 *   containing only {@code ROLE_USER} or {@code ROLE_ADMIN}.
 * - {@code aud} and {@code email} are NOT required.
 */
public class JwtClaimsValidator implements OAuth2TokenValidator<Jwt> {

    public static final String EXPECTED_ALGORITHM = "HS256";
    public static final Set<String> ALLOWED_ROLES = Set.of("ROLE_USER", "ROLE_ADMIN");

    private static final Pattern UUID_PATTERN = Pattern.compile(
            "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$");

    private final JwtProperties properties;
    private final Clock clock;

    public JwtClaimsValidator(JwtProperties properties) {
        this(properties, Clock.systemUTC());
    }

    public JwtClaimsValidator(JwtProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
    }

    @Override
    public OAuth2TokenValidatorResult validate(Jwt jwt) {
        Object alg = jwt.getHeaders().get("alg");
        if (!EXPECTED_ALGORITHM.equals(alg)) {
            return failure("Invalid JWT signing algorithm.");
        }

        if (jwt.getExpiresAt() == null) {
            return failure("Missing required 'exp' claim.");
        }

        Instant issuedAt = jwt.getIssuedAt();
        if (issuedAt == null) {
            return failure("Missing required 'iat' claim.");
        }
        Instant latestAllowedIssuedAt = clock.instant().plus(properties.clockSkew());
        if (issuedAt.isAfter(latestAllowedIssuedAt)) {
            return failure("JWT 'iat' claim is in the future beyond allowed clock skew.");
        }

        if (!isValidUuid(jwt.getSubject())) {
            return failure("Invalid or missing UUID 'sub' claim.");
        }

        if (!isValidUuid(jwt.getId())) {
            return failure("Invalid or missing UUID 'jti' claim.");
        }

        Object tokenType = jwt.getClaim(properties.typeClaim());
        if (!(tokenType instanceof String typeStr) || !properties.tokenType().equals(typeStr)) {
            return failure("Invalid or missing token type claim.");
        }

        Long version = extractVersion(jwt.getClaim(properties.versionClaim()));
        if (version == null || version < 0) {
            return failure("Invalid or missing non-negative '" + properties.versionClaim() + "' claim.");
        }

        if (!hasValidRoles(jwt.getClaim(properties.rolesClaim()))) {
            return failure("Invalid or missing '" + properties.rolesClaim() + "' claim.");
        }

        return OAuth2TokenValidatorResult.success();
    }

    public static boolean isValidUuid(String value) {
        if (value == null || !UUID_PATTERN.matcher(value).matches()) {
            return false;
        }
        try {
            UUID.fromString(value);
            return true;
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    /**
     * Converts a valid UUID string into its canonical lowercase form,
     * preserving exact UUID identity across storage, ownership checks, and
     * Redis key construction.
     */
    public static String canonicalUuid(String value) {
        if (!isValidUuid(value)) {
            throw new IllegalArgumentException("Expected a valid canonical UUID string.");
        }
        return UUID.fromString(value).toString().toLowerCase(Locale.ROOT);
    }

    static Long extractVersion(Object rawVersion) {
        if (rawVersion instanceof Long l) {
            return l;
        }
        if (rawVersion instanceof Integer i) {
            return i.longValue();
        }
        if (rawVersion instanceof Short s) {
            return s.longValue();
        }
        if (rawVersion instanceof Byte b) {
            return b.longValue();
        }
        if (rawVersion instanceof BigInteger bi) {
            try {
                return bi.longValueExact();
            } catch (ArithmeticException ex) {
                return null;
            }
        }
        return null;
    }

    private boolean hasValidRoles(Object rawRoles) {
        if (!(rawRoles instanceof List<?> roleList) || roleList.isEmpty()) {
            return false;
        }
        for (Object item : roleList) {
            if (!(item instanceof String role) || !ALLOWED_ROLES.contains(role)) {
                return false;
            }
        }
        return true;
    }

    private static OAuth2TokenValidatorResult failure(String description) {
        return OAuth2TokenValidatorResult.failure(
                new OAuth2Error("invalid_token", description, null));
    }
}
