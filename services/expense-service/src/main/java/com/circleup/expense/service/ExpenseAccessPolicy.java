package com.circleup.expense.service;

import java.util.UUID;

/**
 * Boundary policy for validating verified JWT caller permissions on group expense and settlement operations.
 */
public interface ExpenseAccessPolicy {

	/**
	 * Verifies that {@code actorUserId} is present and an active member of {@code groupId}.
	 */
	void assertCanAccessGroup(UUID actorUserId, UUID groupId);

	/**
	 * Verifies that {@code actorUserId} is an active member of {@code groupId} and is a party
	 * ({@code fromUserId} or {@code toUserId}) to the settlement.
	 */
	void assertCanRecordSettlement(UUID actorUserId, UUID groupId, UUID fromUserId, UUID toUserId);
}
