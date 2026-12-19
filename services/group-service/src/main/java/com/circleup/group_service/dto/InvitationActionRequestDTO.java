package com.circleup.group_service.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * Request body for accepting or rejecting an invitation.
 * actingUserId names the caller and is currently an UNVERIFIED payload
 * value; the invitation target check becomes cryptographic with JWT.
 */
public record InvitationActionRequestDTO(

        @NotBlank(message = "actingUserId must not be blank")
        String actingUserId
) {
}
