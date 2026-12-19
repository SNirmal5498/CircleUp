package com.circleup.group_service.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request body for PUT /api/groups/{groupId}.
 *
 * name/description are optional (null keeps the stored value).
 * requestingUserId names the caller and is currently an UNVERIFIED payload
 * value; owner enforcement becomes cryptographic once the Auth JWT contract
 * is integrated (see SecurityConfig).
 */
public record GroupUpdateRequestDTO(

        @Size(max = 255, message = "name must be at most 255 characters")
        String name,

        @Size(max = 2000, message = "description must be at most 2000 characters")
        String description,

        @NotBlank(message = "requestingUserId must not be blank")
        String requestingUserId
) {
}
