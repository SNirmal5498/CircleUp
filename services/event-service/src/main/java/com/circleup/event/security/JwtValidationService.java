package com.circleup.event.security;

import com.circleup.event.config.JwtProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.JwtParser;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Service
public class JwtValidationService {

    public static final String CLAIM_ROLES = "roles";
    public static final String CLAIM_TOKEN_TYPE = "tokenType";
    public static final String CLAIM_TOKEN_VERSION = "ver";
    public static final String TOKEN_TYPE_ACCESS = "ACCESS";

    private final JwtProperties jwtProperties;
    private final SecretKey verificationKey;
    private final Clock clock;

    @Autowired
    public JwtValidationService(JwtProperties jwtProperties) {
        this(jwtProperties, Clock.systemUTC());
    }

    public JwtValidationService(
            JwtProperties jwtProperties, Clock clock) {

        this.jwtProperties = Objects.requireNonNull(
                jwtProperties, "jwtProperties must not be null");

        this.clock = Objects.requireNonNull(
                clock, "clock must not be null");

        this.jwtProperties.validate();

        this.verificationKey = Keys.hmacShaKeyFor(
                jwtProperties.getSecret().getBytes(StandardCharsets.UTF_8));
    }

    public Claims parseAndValidateToken(String token) {

        if (token == null || token.isBlank()) {
            throw new IllegalArgumentException(
                    "JWT token must not be blank.");
        }

        Claims claims = buildParser()
                .parseSignedClaims(token)
                .getPayload();

        String subject = claims.getSubject();

        if (subject == null || subject.isBlank()) {
            throw new IllegalArgumentException(
                    "JWT subject (sub) must not be blank.");
        }

        return claims;
    }

    public String extractSubject(Claims claims) {

        Objects.requireNonNull(claims, "claims must not be null");

        String subject = claims.getSubject();

        if (subject == null || subject.isBlank()) {
            throw new IllegalArgumentException(
                    "JWT subject (sub) must not be blank.");
        }

        return subject;
    }

    public UUID extractUserId(Claims claims) {

        String subject = extractSubject(claims);

        try {
            return UUID.fromString(subject.trim());

        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException(
                    "JWT subject (sub) must be a valid UUID.", ex);
        }
    }

    public List<String> extractRoles(Claims claims) {

        Objects.requireNonNull(claims, "claims must not be null");

        Object rawRoles = claims.get(CLAIM_ROLES);

        if (!(rawRoles instanceof List<?> roleList)) {
            return Collections.emptyList();
        }

        return roleList.stream()
                .filter(String.class::isInstance)
                .map(String.class::cast)
                .filter(role -> !role.isBlank())
                .toList();
    }

    public static Long extractTokenVersion(Claims claims) {

        if (claims == null) {
            return null;
        }

        Object raw = claims.get(CLAIM_TOKEN_VERSION);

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
            Claims claims = parseAndValidateToken(token);
            extractUserId(claims);

            return extractTokenVersion(claims) != null;

        } catch (JwtException | IllegalArgumentException ex) {
            return false;
        }
    }

    private JwtParser buildParser() {

        return Jwts.parser()
                .verifyWith(verificationKey)
                .requireIssuer(jwtProperties.getIssuer())
                .require(CLAIM_TOKEN_TYPE, TOKEN_TYPE_ACCESS)
                .clock(() -> Date.from(clock.instant()))
                .build();
    }
}