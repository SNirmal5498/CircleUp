package com.circleup.event.security;

import com.circleup.event.config.JwtProperties;
import com.circleup.event.security.AccessTokenVersionStore.ValidationStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.util.Objects;
import java.util.UUID;

@Service
public class RedisAccessTokenVersionService
        implements AccessTokenVersionStore {

    private static final String DISABLED_MARKER = "DISABLED";
    private static final String DEFAULT_PREFIX = "circleup:auth";

    private static final Logger log =
            LoggerFactory.getLogger(RedisAccessTokenVersionService.class);

    private final StringRedisTemplate redisTemplate;
    private final JwtProperties jwtProperties;

    public RedisAccessTokenVersionService(
            StringRedisTemplate redisTemplate,
            JwtProperties jwtProperties) {

        this.redisTemplate = Objects.requireNonNull(
                redisTemplate, "redisTemplate must not be null");

        this.jwtProperties = Objects.requireNonNull(
                jwtProperties, "jwtProperties must not be null");
    }

    @Override
    public ValidationStatus validateTokenVersion(
            UUID userId, long tokenVersion) {

        if (userId == null || tokenVersion < 0) {
            return ValidationStatus.REVOKED;
        }

        String cached;

        try {
            cached = redisTemplate.opsForValue().get(versionKey(userId));

        } catch (DataAccessException ex) {

            log.error(
                    "Redis token-version store unavailable during validation ({})",
                    ex.getClass().getSimpleName());

            return ValidationStatus.UNAVAILABLE;
        }

        if (cached == null || cached.isBlank()
                || DISABLED_MARKER.equals(cached)) {
            return ValidationStatus.REVOKED;
        }

        try {
            long authoritativeVersion = Long.parseLong(cached.trim());

            return tokenVersion == authoritativeVersion
                    ? ValidationStatus.VALID
                    : ValidationStatus.REVOKED;

        } catch (NumberFormatException ex) {

            log.warn("Corrupt token-version entry in Redis; failing closed");

            return ValidationStatus.REVOKED;
        }
    }

    public String versionKey(UUID userId) {

        String configured = jwtProperties.getRevocation() != null
                ? jwtProperties.getRevocation().getKeyPrefix()
                : null;

        String prefix = (configured == null || configured.isBlank())
                ? DEFAULT_PREFIX
                : configured.trim();

        return prefix + ":tv:" + userId;
    }
}