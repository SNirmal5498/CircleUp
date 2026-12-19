package com.circleup.media.client;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * TEST-ONLY GroupMembershipClient activated exclusively under the explicit "local-dev" Spring profile.
 * Returns true for all group membership checks to enable local end-to-end MinIO and API testing
 * before Group Service integration is available. NEVER enable in production.
 */
@Component
@Profile("local-dev")
public class LocalDevGroupMembershipClient implements GroupMembershipClient {

	private static final Logger log = LoggerFactory.getLogger(LocalDevGroupMembershipClient.class);

	public LocalDevGroupMembershipClient() {
		log.warn("LocalDevGroupMembershipClient is active ('local-dev' profile). "
				+ "All group membership checks will return true. NEVER use this profile in production.");
	}

	@Override
	public boolean isGroupMember(UUID groupId, UUID userId) {
		return true;
	}
}
