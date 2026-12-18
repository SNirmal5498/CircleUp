package com.circleup.group_service.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * Request body for POST /api/groups/{groupId}/invitations.
 * invitedByUserId names the caller and is currently an UNVERIFIED payload
 * value; owner enforcement becomes cryptographic with the Auth JWT contract.
 */
public record InvitationCreateRequestDTO(

        @NotBlank(message = "inviteeUserId must not be blank")
        String inviteeUserId,

        @NotBlank(message = "invitedByUserId must not be blank")
        String invitedByUserId
) {
}
