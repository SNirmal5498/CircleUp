package com.circleup.user_service.cache;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.Locale;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import com.circleup.user_service.dto.UserSearchResultDTO;

/**
 * Cache-aside Valkey cache for non-sensitive user directory summaries
 * ({@code userId}, {@code fullName}, {@code profileImage} only — never email, passwords, or JWTs).
 *
 * Unlike JWT revocation (which fails closed with HTTP 503), ordinary cache errors fail open
 * to PostgreSQL so transient cache blips never disrupt user directory reads.
 */
@Service
public class UserProfileCacheService {

    private static final Logger log = LoggerFactory.getLogger(UserProfileCacheService.class);
    static final String KEY_PREFIX = "circleup:cache:user:summary:";
    private static final String FORMAT_VERSION = "v1";

    private final StringRedisTemplate redisTemplate;
    private final boolean enabled;
    private final Duration ttl;

    @Autowired
    public UserProfileCacheService(
            StringRedisTemplate redisTemplate,
            @Value("${circleup.cache.user-profile.enabled:true}") boolean enabled,
            @Value("${circleup.cache.user-profile.ttl:5m}") Duration ttl) {
        this.redisTemplate = redisTemplate;
        this.enabled = enabled;
        this.ttl = (ttl == null || ttl.isNegative() || ttl.isZero()) ? Duration.ofMinutes(5) : ttl;
    }

    public Optional<UserSummaryCacheEntry> get(String userId) {
        if (!enabled || userId == null || userId.isBlank()) {
            return Optional.empty();
        }
        String key = buildKey(userId);
        try {
            String raw = redisTemplate.opsForValue().get(key);
            if (raw == null || raw.isBlank()) {
                return Optional.empty();
            }
            Optional<UserSummaryCacheEntry> parsed = decode(userId.trim(), raw);
            if (parsed.isEmpty()) {
                log.warn("Discarding corrupt user summary cache entry");
            }
            return parsed;
        } catch (RuntimeException ex) {
            log.warn("Valkey cache GET failed for user summary ({}); falling back to database",
                    ex.getClass().getSimpleName());
            return Optional.empty();
        }
    }

    public void put(UserSearchResultDTO summary) {
        if (!enabled || summary == null || summary.userId() == null || summary.userId().isBlank()) {
            return;
        }
        String key = buildKey(summary.userId());
        String encoded = encode(summary.fullName(), summary.profileImage());
        try {
            redisTemplate.opsForValue().set(key, encoded, ttl);
        } catch (RuntimeException ex) {
            log.warn("Valkey cache SET failed for user summary ({}); continuing without cache",
                    ex.getClass().getSimpleName());
        }
    }

    public void evict(String userId) {
        if (!enabled || userId == null || userId.isBlank()) {
            return;
        }
        try {
            redisTemplate.delete(buildKey(userId));
        } catch (RuntimeException ex) {
            log.warn("Valkey cache DEL failed for user summary ({})",
                    ex.getClass().getSimpleName());
        }
    }

    public static String buildKey(String userId) {
        return KEY_PREFIX + userId.trim().toLowerCase(Locale.ROOT);
    }

    static String encode(String fullName, String profileImage) {
        String nameB64 = Base64.getUrlEncoder().withoutPadding()
                .encodeToString((fullName != null ? fullName : "").getBytes(StandardCharsets.UTF_8));
        String imgB64 = Base64.getUrlEncoder().withoutPadding()
                .encodeToString((profileImage != null ? profileImage : "").getBytes(StandardCharsets.UTF_8));
        return FORMAT_VERSION + "|" + nameB64 + "|" + imgB64;
    }

    static Optional<UserSummaryCacheEntry> decode(String userId, String raw) {
        String[] parts = raw.split("\\|", -1);
        if (parts.length != 3 || !FORMAT_VERSION.equals(parts[0])) {
            return Optional.empty();
        }
        try {
            String fullName = new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8);
            String profileImageRaw = new String(Base64.getUrlDecoder().decode(parts[2]), StandardCharsets.UTF_8);
            String profileImage = profileImageRaw.isEmpty() ? null : profileImageRaw;
            return Optional.of(new UserSummaryCacheEntry(userId, fullName, profileImage));
        } catch (IllegalArgumentException ex) {
            return Optional.empty();
        }
    }

    public record UserSummaryCacheEntry(String userId, String fullName, String profileImage) {
        public UserSearchResultDTO toSearchResult() {
            return new UserSearchResultDTO(userId, fullName, null, profileImage);
        }
    }
}
