package com.circleup.group_service.dto;

/**
 * Optional request body for invitation actions.
 * Caller identity is always derived from the validated JWT subject; actingUserId is ignored if supplied.
 */
public record InvitationActionRequestDTO(String actingUserId) {
    public InvitationActionRequestDTO() {
        this(null);
    }
}
