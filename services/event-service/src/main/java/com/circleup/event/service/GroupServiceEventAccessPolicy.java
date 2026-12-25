package com.circleup.event.service;

import com.circleup.event.client.GroupMembershipClient;
import org.springframework.stereotype.Component;

import java.util.Objects;
import java.util.UUID;

/**
 * Uses Group Service to verify access to group events.
 */
@Component
public class GroupServiceEventAccessPolicy implements EventAccessPolicy {

    private final GroupMembershipClient groupMembershipClient;

    public GroupServiceEventAccessPolicy(
            GroupMembershipClient groupMembershipClient) {
        this.groupMembershipClient = Objects.requireNonNull(
                groupMembershipClient,
                "groupMembershipClient must not be null");
    }

    @Override
    public void assertCanAccessGroup(UUID actorUserId, UUID groupId) {

        Objects.requireNonNull(groupId, "Group ID must not be null");

        if (actorUserId == null) {
            throw new EventAccessDeniedException(
                    "Authenticated user identity is required");
        }

        if (!groupMembershipClient.isGroupMember(groupId, actorUserId)) {
            throw new EventAccessDeniedException(
                    "User " + actorUserId
                            + " is not a member of group " + groupId);
        }
    }

    @Override
    public void assertCanManageEvent(UUID actorUserId, UUID groupId, UUID createdByUserId) {
        assertCanAccessGroup(actorUserId, groupId);
        if (!actorUserId.equals(createdByUserId)
                && !groupMembershipClient.isGroupOwner(groupId, actorUserId)) {
            throw new EventAccessDeniedException(
                    "Only the event creator or group owner can modify or cancel this event.");
        }
    }
}
