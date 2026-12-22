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
        Instant updatedAt,
        Instant expiresAt,
        String groupName,
        String inviterName
) {
    public InvitationResponseDTO(
            String invitationId,
            String groupId,
            String inviteeUserId,
            String invitedByUserId,
            String status,
            Instant createdAt,
            Instant updatedAt,
            Instant expiresAt,
            String groupName) {
        this(invitationId, groupId, inviteeUserId, invitedByUserId, status, createdAt, updatedAt, expiresAt, groupName, null);
    }

    public InvitationResponseDTO(
            String invitationId,
            String groupId,
            String inviteeUserId,
            String invitedByUserId,
            String status,
            Instant createdAt,
            Instant updatedAt,
            Instant expiresAt) {
        this(invitationId, groupId, inviteeUserId, invitedByUserId, status, createdAt, updatedAt, expiresAt, null, null);
    }

    public InvitationResponseDTO(
            String invitationId,
            String groupId,
            String inviteeUserId,
            String invitedByUserId,
            String status,
            Instant createdAt,
            Instant updatedAt) {
        this(invitationId, groupId, inviteeUserId, invitedByUserId, status, createdAt, updatedAt, null, null, null);
    }
}
