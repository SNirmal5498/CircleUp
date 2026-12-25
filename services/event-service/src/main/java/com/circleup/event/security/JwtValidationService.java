package com.circleup.event.security;

import com.circleup.event.config.JwtProperties;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSVerifier;
import com.nimbusds.jose.crypto.MACVerifier;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.nimbusds.jwt.proc.BadJWTException;
import com.nimbusds.jwt.proc.DefaultJWTClaimsVerifier;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.text.ParseException;
import java.time.Clock;
import java.time.Instant;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

@Service
public class JwtValidationService {

    public static final String CLAIM_ROLES = "roles";
    public static final String CLAIM_TOKEN_TYPE = "tokenType";
    public static final String CLAIM_TOKEN_VERSION = "ver";
    public static final String TOKEN_TYPE_ACCESS = "ACCESS";

    private static final String HMAC_SHA256_ALGORITHM = "HmacSHA256";
    private static final Set<String> REQUIRED_CLAIMS = Set.of("sub", "iss", "exp", CLAIM_TOKEN_TYPE);

    private final JwtProperties jwtProperties;
    private final JWSVerifier signatureVerifier;
    private final DefaultJWTClaimsVerifier<SecurityContext> claimsVerifier;
    private final Clock clock;

    @Autowired
    public JwtValidationService(JwtProperties jwtProperties) {
        this(jwtProperties, Clock.systemUTC());
    }

    public JwtValidationService(JwtProperties jwtProperties, Clock clock) {
        this.jwtProperties = Objects.requireNonNull(
                jwtProperties, "jwtProperties must not be null");
        this.clock = Objects.requireNonNull(
                clock, "clock must not be null");

        this.jwtProperties.validate();

        byte[] secretBytes = jwtProperties.getSecret().getBytes(StandardCharsets.UTF_8);
        SecretKey verificationKey = new SecretKeySpec(secretBytes, HMAC_SHA256_ALGORITHM);
        try {
            this.signatureVerifier = new MACVerifier(verificationKey);
        } catch (JOSEException ex) {
            throw new IllegalStateException("Failed to initialize Nimbus HMAC verifier.", ex);
        }

        JWTClaimsSet exactMatchClaims = new JWTClaimsSet.Builder()
                .issuer(this.jwtProperties.getIssuer())
                .claim(CLAIM_TOKEN_TYPE, TOKEN_TYPE_ACCESS)
                .build();

        this.claimsVerifier = new DefaultJWTClaimsVerifier<>(exactMatchClaims, REQUIRED_CLAIMS) {
            @Override
            protected Date currentTime() {
                return Date.from(JwtValidationService.this.clock.instant());
            }
        };
        this.claimsVerifier.setMaxClockSkew(0);
    }

    public JWTClaimsSet parseAndValidateToken(String token) {
        if (token == null || token.isBlank()) {
            throw new IllegalArgumentException("JWT token must not be blank.");
        }

        SignedJWT signedJwt;
        try {
            signedJwt = SignedJWT.parse(token);
        } catch (ParseException ex) {
            throw new JwtValidationException(
                    JwtValidationException.Reason.MALFORMED_TOKEN,
                    "Malformed JWT token.",
                    ex);
        }

        if (!JWSAlgorithm.HS256.equals(signedJwt.getHeader().getAlgorithm())) {
            throw new JwtValidationException(
                    JwtValidationException.Reason.UNSUPPORTED_ALGORITHM,
                    "Unsupported JWT signing algorithm; expected HS256.");
        }

        boolean signatureValid;
        try {
            signatureValid = signedJwt.verify(signatureVerifier);
        } catch (JOSEException ex) {
            throw new JwtValidationException(
                    JwtValidationException.Reason.INVALID_SIGNATURE,
                    "JWT signature verification failed.",
                    ex);
        }

        if (!signatureValid) {
            throw new JwtValidationException(
                    JwtValidationException.Reason.INVALID_SIGNATURE,
                    "JWT signature does not match.");
        }

        JWTClaimsSet claims;
        try {
            claims = signedJwt.getJWTClaimsSet();
        } catch (ParseException ex) {
            throw new JwtValidationException(
                    JwtValidationException.Reason.MALFORMED_TOKEN,
                    "Malformed JWT claims payload.",
                    ex);
        }

        validateClaims(claims);
        return claims;
    }

    private void validateClaims(JWTClaimsSet claims) {
        Instant now = clock.instant();

        Date expirationTime = claims.getExpirationTime();
        if (expirationTime == null) {
            throw new JwtValidationException(
                    JwtValidationException.Reason.MISSING_EXPIRATION,
                    "JWT expiration (exp) claim is required.");
        }
        if (!expirationTime.toInstant().isAfter(now)) {
            throw new JwtValidationException(
                    JwtValidationException.Reason.TOKEN_EXPIRED,
                    "JWT token is expired.");
        }

        Date notBeforeTime = claims.getNotBeforeTime();
        if (notBeforeTime != null && notBeforeTime.toInstant().isAfter(now)) {
            throw new JwtValidationException(
                    JwtValidationException.Reason.TOKEN_NOT_YET_VALID,
                    "JWT token is not yet valid.");
        }

        if (!Objects.equals(jwtProperties.getIssuer(), claims.getIssuer())) {
            throw new JwtValidationException(
                    JwtValidationException.Reason.INVALID_ISSUER,
                    "JWT issuer does not match configured issuer.");
        }

        if (!TOKEN_TYPE_ACCESS.equals(claims.getClaim(CLAIM_TOKEN_TYPE))) {
            throw new JwtValidationException(
                    JwtValidationException.Reason.INVALID_TOKEN_TYPE,
                    "JWT tokenType claim must be ACCESS.");
        }

        String subject = claims.getSubject();
        if (subject == null || subject.isBlank()) {
            throw new JwtValidationException(
                    JwtValidationException.Reason.MISSING_SUBJECT,
                    "JWT subject (sub) must not be blank.");
        }

        try {
            claimsVerifier.verify(claims, null);
        } catch (BadJWTException ex) {
            throw new JwtValidationException(
                    JwtValidationException.Reason.INVALID_CLAIMS,
                    ex.getMessage(),
                    ex);
        }
    }

    public String extractSubject(JWTClaimsSet claims) {
        Objects.requireNonNull(claims, "claims must not be null");

        String subject = claims.getSubject();
        if (subject == null || subject.isBlank()) {
            throw new IllegalArgumentException("JWT subject (sub) must not be blank.");
        }

        return subject;
    }

    public UUID extractUserId(JWTClaimsSet claims) {
        String subject = extractSubject(claims);

        try {
            return UUID.fromString(subject.trim());
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException(
                    "JWT subject (sub) must be a valid UUID.", ex);
        }
    }

    public List<String> extractRoles(JWTClaimsSet claims) {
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

    public static Long extractTokenVersion(JWTClaimsSet claims) {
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

    public boolean isTokenValid(String token) {
        if (token == null || token.isBlank()) {
            return false;
        }

        try {
            JWTClaimsSet claims = parseAndValidateToken(token);
            extractUserId(claims);
            return extractTokenVersion(claims) != null;
        } catch (JwtValidationException | IllegalArgumentException ex) {
            return false;
        }
    }
}
