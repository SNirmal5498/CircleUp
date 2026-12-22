package com.circleup.media.client;

import java.util.UUID;

/**
 * Legacy fail-closed placeholder superseded by {@link HttpGroupMembershipClient}.
 * No longer registered as a Spring bean in production profiles.
 */
public class PendingGroupMembershipClient implements GroupMembershipClient {

	@Override
	public boolean isGroupMember(UUID groupId, UUID userId) {
		throw new GroupMembershipUnavailableException(
				"Group membership verification is unavailable until Group Service API integration is configured."
		);
	}
}
