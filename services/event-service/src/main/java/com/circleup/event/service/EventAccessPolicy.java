package com.circleup.event.service;

import java.util.UUID;

/**
 * Defines access checks for Event Service operations.
 */
public interface EventAccessPolicy {

    /**
     * Verifies that the authenticated user is an active
     * member of the requested group.
     */
    void assertCanAccessGroup(UUID actorUserId, UUID groupId);
}
