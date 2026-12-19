package com.circleup.group_service.dto;

import java.time.Instant;
import java.util.List;

/** Full response body for a single group, including its member list. */
public record GroupResponseDTO(
        String groupId,
        String name,
        String description,
        String createdByUserId,
        Instant createdAt,
        List<GroupMemberDTO> members
) {
}
