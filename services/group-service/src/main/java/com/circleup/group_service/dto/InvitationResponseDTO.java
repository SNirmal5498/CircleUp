package com.circleup.group_service.dto;

import java.time.Instant;

/** Response body for invitation endpoints. */
public record InvitationResponseDTO(
        String invitationId,
        String groupId,
        String inviteeUserId,
        String invitedByUserId,
        String status,
        Instant createdAt,
        Instant updatedAt
) {
}
