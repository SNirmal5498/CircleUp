package com.circleup.user_service.dto;

/**
 * Minimal public profile projection returned by user search for invitations.
 * Intentionally excludes bio and any private/auth data.
 */
public record UserSearchResultDTO(
        String userId,
        String fullName,
        String email,
        String profileImage
) {
}
