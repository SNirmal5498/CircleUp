package com.circleup.group_service.dto;

import java.time.Instant;

/** One member entry inside a group response. userId references User Service data. */
public record GroupMemberDTO(
        String userId,
        String role,
        Instant memberSince
) {
}
