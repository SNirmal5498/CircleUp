package com.circleup.group_service.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Request body for POST /api/groups/{groupId}/invitations.
 * Caller identity is always derived from the validated JWT subject; invitedByUserId is ignored if supplied.
 */
public record InvitationCreateRequestDTO(

        @NotBlank(message = "inviteeUserId must not be blank")
        @Size(max = 255, message = "inviteeUserId must be at most 255 characters")
        @Pattern(
                regexp = "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$",
                message = "inviteeUserId must be a valid UUID"
        )
        String inviteeUserId,

        String invitedByUserId
) {
    public InvitationCreateRequestDTO(String inviteeUserId) {
        this(inviteeUserId, null);
    }
}
