package com.circleup.user_service.dto;

/**
 * Response body returned by every User Service endpoint.
 *
 * It contains exactly the profile fields the API exposes and never the
 * JPA entity itself, so internal persistence changes cannot leak into
 * the public contract.
 */
public record UserResponseDTO(
        String userId,
        String fullName,
        String email,
        String bio,
        String profileImage
) {
}
