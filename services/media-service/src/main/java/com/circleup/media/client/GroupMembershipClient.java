package com.circleup.media.client;

import java.util.UUID;

/**
 * Integration boundary for verifying group membership with Group Service.
 */
public interface GroupMembershipClient {

	/**
	 * Returns true if the given user is an active member of the target group.
	 */
	boolean isGroupMember(UUID groupId, UUID userId);
}
