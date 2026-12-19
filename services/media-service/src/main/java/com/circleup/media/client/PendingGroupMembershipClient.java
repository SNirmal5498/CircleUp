package com.circleup.media.client;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Fail-closed default implementation until Group Service publishes its membership verification API contract.
 */
@Component
@Profile("!local-dev")
public class PendingGroupMembershipClient implements GroupMembershipClient {

	@Override
	public boolean isGroupMember(UUID groupId, UUID userId) {
		throw new GroupMembershipUnavailableException(
				"Group membership verification is unavailable until Group Service API integration is configured."
		);
	}
}
