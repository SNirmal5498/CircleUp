package com.circleup.user_service.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

/**
 * Unit tests for {@link RedisTokenVersionStore} confirming exact key format,
 * canonical lowercase UUIDs, read-only GET usage, missing-key handling, and
 * connection-failure translation.
 */
class RedisTokenVersionStoreTest {

    private static final UUID USER_ID = UUID.fromString("11111111-AAAA-BBBB-CCCC-222222222222");

    private StringRedisTemplate redisTemplate;
    private ValueOperations<String, String> valueOperations;

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() {
        redisTemplate = Mockito.mock(StringRedisTemplate.class);
        valueOperations = Mockito.mock(ValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
    }

    @Test
    void buildsCanonicalLowercaseKeyWithDefaultAndBlankPrefix() {
        RedisTokenVersionStore defaultStore =
                new RedisTokenVersionStore(redisTemplate, new TokenVersionProperties(null));
        RedisTokenVersionStore blankStore =
                new RedisTokenVersionStore(redisTemplate, new TokenVersionProperties("   "));

        String expected = "circleup:auth:tv:11111111-aaaa-bbbb-cccc-222222222222";
        assertEquals(expected, defaultStore.buildKey(USER_ID));
        assertEquals(expected, blankStore.buildKey(USER_ID));
    }

    @Test
    void buildsKeyWithCustomPrefixAndPerformsReadOnlyGetOnly() {
        RedisTokenVersionStore store =
                new RedisTokenVersionStore(redisTemplate, new TokenVersionProperties("custom:auth"));
        String expectedKey = "custom:auth:tv:11111111-aaaa-bbbb-cccc-222222222222";
        when(valueOperations.get(expectedKey)).thenReturn("42");

        Optional<String> result = store.getTokenVersionValue(USER_ID);

        assertEquals(Optional.of("42"), result);
        verify(redisTemplate).opsForValue();
        verify(valueOperations).get(expectedKey);
        verifyNoMoreInteractions(redisTemplate, valueOperations);
    }

    @Test
    void returnsEmptyWhenKeyIsMissing() {
        RedisTokenVersionStore store =
                new RedisTokenVersionStore(redisTemplate, new TokenVersionProperties("circleup:auth"));
        String expectedKey = "circleup:auth:tv:11111111-aaaa-bbbb-cccc-222222222222";
        when(valueOperations.get(expectedKey)).thenReturn(null);

        Optional<String> result = store.getTokenVersionValue(USER_ID);

        assertTrue(result.isEmpty());
        verify(redisTemplate).opsForValue();
        verify(valueOperations).get(expectedKey);
        verifyNoMoreInteractions(redisTemplate, valueOperations);
    }

    @Test
    void wrapsRedisConnectionFailureAsUnavailableException() {
        RedisTokenVersionStore store =
                new RedisTokenVersionStore(redisTemplate, new TokenVersionProperties("circleup:auth"));
        String expectedKey = "circleup:auth:tv:11111111-aaaa-bbbb-cccc-222222222222";
        when(valueOperations.get(expectedKey))
                .thenThrow(new RedisConnectionFailureException("Unable to connect to redis:6379"));

        assertThrows(TokenVersionCheckUnavailableException.class,
                () -> store.getTokenVersionValue(USER_ID));
        verify(redisTemplate).opsForValue();
        verify(valueOperations).get(expectedKey);
        verifyNoMoreInteractions(redisTemplate, valueOperations);
    }
}
