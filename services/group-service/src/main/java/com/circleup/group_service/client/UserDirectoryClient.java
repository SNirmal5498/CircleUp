package com.circleup.group_service.client;

import java.util.Collection;
import java.util.Map;

/**
 * Integration boundary for looking up user existence and display names against User Service.
 */
public interface UserDirectoryClient {

    /**
     * Returns {@code true} if the user exists, {@code false} if User Service returns 404,
     * and throws {@link com.circleup.group_service.exception.UserServiceUnavailableException}
     * if User Service is unavailable or fails unexpectedly.
     */
    boolean userExists(String userId);

    /**
     * Best-effort batch lookup returning a map of {@code userId -> fullName} for the requested IDs.
     * Missing users or lookup failures are omitted so callers can fall back gracefully.
     */
    default Map<String, String> findDisplayNamesByUserIds(Collection<String> userIds) {
        return Map.of();
    }
}
