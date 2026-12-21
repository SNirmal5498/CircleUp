package com.circleup.expense.client;

import java.util.UUID;

/**
 * Integration boundary for verifying active group membership with Group Service.
 */
public interface GroupMembershipClient {

	/**
	 * Returns {@code true} only when Group Service confirms {@code userId} is a member of {@code groupId}.
	 * Implementations must fail closed by throwing {@link GroupMembershipUnavailableException}
	 * when membership cannot be verified.
	 */
	boolean isGroupMember(UUID groupId, UUID userId);
}
