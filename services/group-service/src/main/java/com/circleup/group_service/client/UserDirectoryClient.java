package com.circleup.group_service.client;

/**
 * Integration boundary for verifying invitee existence against User Service.
 */
public interface UserDirectoryClient {

    /**
     * Returns {@code true} if the user exists, {@code false} if User Service returns 404,
     * and throws {@link com.circleup.group_service.exception.UserServiceUnavailableException}
     * if User Service is unavailable or fails unexpectedly.
     */
    boolean userExists(String userId);
}
