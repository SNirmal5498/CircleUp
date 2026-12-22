package com.circleup.user_service.security;

import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Validates the JWT {@code ver} claim against Auth Service's read-only Redis
 * token-version store.
 *
 * Confirmed validation rules:
 * - JWT {@code ver} must be a non-negative long.
 * - Exact match between JWT {@code ver} and Redis decimal long: valid.
 * - Mismatch: HTTP 401 {@code TOKEN_REVOKED}.
 * - Literal {@code DISABLED}: HTTP 401 {@code TOKEN_REVOKED}.
 * - Missing key: HTTP 401 {@code TOKEN_REVOKED} (never treated as version 0).
 * - Invalid / non-numeric / negative / overflowing Redis value: HTTP 401 {@code TOKEN_REVOKED}.
 * - Redis unavailable or lookup error: HTTP 503 {@code AUTH_REVOCATION_UNAVAILABLE}.
 */
public class TokenVersionJwtValidator implements OAuth2TokenValidator<Jwt> {

    private static final Logger log = LoggerFactory.getLogger(TokenVersionJwtValidator.class);

    public static final String DISABLED_VALUE = "DISABLED";
    public static final String ERROR_REVOCATION_UNAVAILABLE = "auth_revocation_unavailable";
    public static final String ERROR_TOKEN_REVOKED = "token_revoked";

    private static final Pattern NON_NEGATIVE_DECIMAL_LONG = Pattern.compile("^[0-9]+$");

    private final TokenVersionStore tokenVersionStore;
    private final String versionClaim;

    public TokenVersionJwtValidator(TokenVersionStore tokenVersionStore, String versionClaim) {
        this.tokenVersionStore = tokenVersionStore;
        this.versionClaim = versionClaim;
    }

    @Override
    public OAuth2TokenValidatorResult validate(Jwt jwt) {
        if (!JwtClaimsValidator.isValidUuid(jwt.getSubject())) {
            return OAuth2TokenValidatorResult.failure(
                    new OAuth2Error("invalid_token", "Invalid or missing UUID 'sub' claim.", null));
        }

        Long tokenVersion = JwtClaimsValidator.extractVersion(jwt.getClaim(versionClaim));
        if (tokenVersion == null || tokenVersion < 0) {
            return OAuth2TokenValidatorResult.failure(
                    new OAuth2Error("invalid_token",
                            "Invalid or missing non-negative '" + versionClaim + "' claim.", null));
        }

        UUID userId = UUID.fromString(jwt.getSubject());
        Optional<String> rawStoredValue;
        try {
            rawStoredValue = tokenVersionStore.getTokenVersionValue(userId);
        } catch (TokenVersionCheckUnavailableException ex) {
            log.warn("Token revocation store unavailable for userId={}: {}", userId, ex.getMessage());
            return OAuth2TokenValidatorResult.failure(
                    new OAuth2Error(ERROR_REVOCATION_UNAVAILABLE,
                            "Authentication revocation service is unavailable.", null));
        } catch (RuntimeException ex) {
            log.warn("Token revocation lookup failed for userId={}", userId, ex);
            return OAuth2TokenValidatorResult.failure(
                    new OAuth2Error(ERROR_REVOCATION_UNAVAILABLE,
                            "Authentication revocation service is unavailable.", null));
        }

        if (rawStoredValue.isEmpty()) {
            log.debug("Token version key missing for userId={}; rejecting as revoked.", userId);
            return revoked("Token has been revoked.");
        }

        String value = rawStoredValue.get();
        if (DISABLED_VALUE.equals(value)) {
            log.debug("Token version is DISABLED for userId={}; rejecting as revoked.", userId);
            return revoked("Token has been revoked.");
        }

        Long storedVersion = parseNonNegativeDecimalLong(value);
        if (storedVersion == null) {
            log.warn("Invalid token version value format in Redis for userId={}; rejecting as revoked.", userId);
            return revoked("Token has been revoked.");
        }

        if (!storedVersion.equals(tokenVersion)) {
            return revoked("Token version does not match current active version.");
        }

        return OAuth2TokenValidatorResult.success();
    }

    static Long parseNonNegativeDecimalLong(String rawValue) {
        if (rawValue == null || !NON_NEGATIVE_DECIMAL_LONG.matcher(rawValue).matches()) {
            return null;
        }
        try {
            return Long.parseLong(rawValue);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static OAuth2TokenValidatorResult revoked(String description) {
        return OAuth2TokenValidatorResult.failure(
                new OAuth2Error(ERROR_TOKEN_REVOKED, description, null));
    }
}
