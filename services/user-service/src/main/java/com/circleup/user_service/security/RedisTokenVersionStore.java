package com.circleup.user_service.security;

import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.redis.core.StringRedisTemplate;

/**
 * Read-only Redis implementation of {@link TokenVersionStore}.
 *
 * Strictly executes Redis {@code GET} only via {@code opsForValue().get(key)}.
 * Never writes, deletes, expires, or overwrites any key — Auth Service is the
 * sole writer of token-version entries.
 */
public class RedisTokenVersionStore implements TokenVersionStore {

    static final String KEY_SEGMENT = ":tv:";

    private final StringRedisTemplate redisTemplate;
    private final TokenVersionProperties properties;

    public RedisTokenVersionStore(StringRedisTemplate redisTemplate,
            TokenVersionProperties properties) {
        this.redisTemplate = redisTemplate;
        this.properties = properties;
    }

    /** Builds {@code <prefix>:tv:<canonical-lowercase-uuid>}. */
    public String buildKey(UUID userId) {
        return properties.keyPrefix() + KEY_SEGMENT + userId.toString().toLowerCase(Locale.ROOT);
    }

    @Override
    public Optional<String> getTokenVersionValue(UUID userId) {
        String key = buildKey(userId);
        try {
            return Optional.ofNullable(redisTemplate.opsForValue().get(key));
        } catch (RuntimeException ex) {
            throw new TokenVersionCheckUnavailableException(
                    "Unable to query Redis token-version store.", ex);
        }
    }
}
