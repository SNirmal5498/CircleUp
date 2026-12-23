package com.circleup.user_service.cache;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import com.circleup.user_service.dto.UserSearchResultDTO;

class UserProfileCacheServiceTest {

    private StringRedisTemplate redisTemplate;
    private ValueOperations<String, String> valueOps;
    private UserProfileCacheService cacheService;

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() {
        redisTemplate = mock(StringRedisTemplate.class);
        valueOps = mock(ValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        cacheService = new UserProfileCacheService(redisTemplate, true, Duration.ofMinutes(5));
    }

    @Test
    void cacheMissReturnsEmpty() {
        String id = UUID.randomUUID().toString();
        when(valueOps.get(UserProfileCacheService.buildKey(id))).thenReturn(null);
        assertTrue(cacheService.get(id).isEmpty());
    }

    @Test
    void cachePutAndHitPreservesSummaryWithoutEmail() {
        String id = UUID.randomUUID().toString();
        UserSearchResultDTO summary = new UserSearchResultDTO(id, "Nirmal S", "secret@example.com", "/avatars/a.png");

        String encoded = UserProfileCacheService.encode("Nirmal S", "/avatars/a.png");
        assertFalse(encoded.contains("secret@example.com"));

        cacheService.put(summary);
        verify(valueOps).set(eq(UserProfileCacheService.buildKey(id)), eq(encoded), eq(Duration.ofMinutes(5)));

        when(valueOps.get(UserProfileCacheService.buildKey(id))).thenReturn(encoded);
        Optional<UserProfileCacheService.UserSummaryCacheEntry> hit = cacheService.get(id);
        assertTrue(hit.isPresent());
        assertEquals("Nirmal S", hit.get().fullName());
        assertEquals("/avatars/a.png", hit.get().profileImage());
        assertNull(hit.get().toSearchResult().email());
    }

    @Test
    void isolatesKeysAcrossUsers() {
        String idA = UUID.randomUUID().toString();
        String idB = UUID.randomUUID().toString();
        assertFalse(UserProfileCacheService.buildKey(idA).equals(UserProfileCacheService.buildKey(idB)));
        assertTrue(UserProfileCacheService.buildKey(idA).startsWith("circleup:cache:user:summary:"));
    }

    @Test
    void evictDeletesUserKey() {
        String id = UUID.randomUUID().toString();
        cacheService.evict(id);
        verify(redisTemplate).delete(UserProfileCacheService.buildKey(id));
    }

    @Test
    void discardsCorruptCachePayload() {
        String id = UUID.randomUUID().toString();
        when(valueOps.get(UserProfileCacheService.buildKey(id))).thenReturn("corrupt-entry");
        assertTrue(cacheService.get(id).isEmpty());
    }

    @Test
    void failsOpenWhenValkeyIsUnavailable() {
        String id = UUID.randomUUID().toString();
        when(valueOps.get(anyString())).thenThrow(new DataAccessResourceFailureException("Valkey down"));
        assertTrue(cacheService.get(id).isEmpty());

        doThrow(new DataAccessResourceFailureException("Valkey down"))
                .when(valueOps).set(anyString(), anyString(), any(Duration.class));
        cacheService.put(new UserSearchResultDTO(id, "Test", null, null));

        doThrow(new DataAccessResourceFailureException("Valkey down"))
                .when(redisTemplate).delete(anyString());
        cacheService.evict(id);
    }
}
