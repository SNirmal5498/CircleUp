package com.circleup.group_service.dto;

import jakarta.validation.constraints.NotBlank;

/** Request body for PATCH /api/groups/{groupId}/members/{userId}/role. */
public record MemberRoleUpdateRequestDTO(
        @NotBlank(message = "role must not be blank")
        String role
) {
}
