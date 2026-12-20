package com.circleup.expense.service;

import java.util.UUID;

/**
 * Boundary policy for validating acting user permissions on expense and settlement operations.
 * Designed as an extension seam for future JWT/group-membership integration without requiring
 * cross-service calls during standalone Expense Service execution.
 */
public interface ExpenseAccessPolicy {

	/**
	 * Parses an optional acting user identifier header into a {@link UUID}, or returns {@code null}
	 * when no actor header was supplied.
	 */
	UUID resolveOptionalActorUserId(String actorHeader);

	/**
	 * Verifies whether {@code actorUserId} (when provided) is allowed to read or mutate group expenses.
	 */
	void assertCanAccessGroup(UUID actorUserId, UUID groupId);

	/**
	 * Verifies whether {@code actorUserId} (when provided) is allowed to record a settlement
	 * between {@code fromUserId} and {@code toUserId} in {@code groupId}.
	 */
	void assertCanRecordSettlement(UUID actorUserId, UUID groupId, UUID fromUserId, UUID toUserId);
}
