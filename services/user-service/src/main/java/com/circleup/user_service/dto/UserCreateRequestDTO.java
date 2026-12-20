package com.circleup.user_service.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request body for POST /api/users.
 *
 * Validation rules mirror the database column sizes from migration V1
 * (VARCHAR(255)) so a validated request can always be persisted.
 */
public record UserCreateRequestDTO(

        @Size(max = 255, message = "userId must be at most 255 characters")
        String userId,

        @NotBlank(message = "fullName must not be blank")
        @Size(max = 255, message = "fullName must be at most 255 characters")
        String fullName,

        @NotBlank(message = "email must not be blank")
        @Email(message = "email must be a well-formed address")
        @Size(max = 255, message = "email must be at most 255 characters")
        String email,

        @Size(max = 255, message = "bio must be at most 255 characters")
        String bio,

        @Size(max = 255, message = "profileImage must be at most 255 characters")
        String profileImage
) {
    /** Backward-compatible constructor when caller does not specify an external Auth userId. */
    public UserCreateRequestDTO(String fullName, String email, String bio, String profileImage) {
        this(null, fullName, email, bio, profileImage);
    }
}
