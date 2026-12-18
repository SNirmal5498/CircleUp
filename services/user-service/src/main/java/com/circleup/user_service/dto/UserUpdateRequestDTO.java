package com.circleup.user_service.dto;

import jakarta.validation.constraints.Size;

/**
 * Request body for PUT /api/users/{userId}.
 *
 * Update semantics: every field is optional and a null field means
 * "leave the stored value unchanged". The email address is intentionally
 * not updatable here because account identity belongs to Auth Service.
 */
public record UserUpdateRequestDTO(

        @Size(max = 255, message = "fullName must be at most 255 characters")
        String fullName,

        @Size(max = 255, message = "bio must be at most 255 characters")
        String bio,

        @Size(max = 255, message = "profileImage must be at most 255 characters")
        String profileImage
) {
}
