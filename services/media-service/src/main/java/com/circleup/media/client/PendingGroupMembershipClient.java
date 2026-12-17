package com.circleup.media.client;

import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Fail-closed placeholder until Group Service publishes its membership verification API contract.
 */
@Component
public class PendingGroupMembershipClient implements GroupMembershipClient {

	@Override
	public boolean isGroupMember(UUID groupId, UUID userId) {
		throw new GroupMembershipUnavailableException(
				"Group membership verification is unavailable until Group Service API integration is configured."
		);
	}
}
