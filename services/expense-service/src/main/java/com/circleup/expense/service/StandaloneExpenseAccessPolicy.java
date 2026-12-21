package com.circleup.expense.service;

import org.springframework.stereotype.Component;

import java.util.Objects;
import java.util.UUID;

/**
 * Standalone boundary access policy used before cross-service JWT/group integration.
 */
@Component
public class StandaloneExpenseAccessPolicy implements ExpenseAccessPolicy {

	@Override
	public UUID resolveOptionalActorUserId(String actorHeader) {
		if (actorHeader == null || actorHeader.isBlank()) {
			return null;
		}
		try {
			return UUID.fromString(actorHeader.trim());
		} catch (IllegalArgumentException ex) {
			throw new IllegalArgumentException("Invalid X-User-Id header: must be a valid UUID");
		}
	}

	@Override
	public void assertCanAccessGroup(UUID actorUserId, UUID groupId) {
		Objects.requireNonNull(groupId, "Group ID must not be null");
	}

	@Override
	public void assertCanRecordSettlement(UUID actorUserId, UUID groupId, UUID fromUserId, UUID toUserId) {
		Objects.requireNonNull(groupId, "Group ID must not be null");
		Objects.requireNonNull(fromUserId, "From user ID must not be null");
		Objects.requireNonNull(toUserId, "To user ID must not be null");

		if (actorUserId != null && !actorUserId.equals(fromUserId) && !actorUserId.equals(toUserId)) {
			throw new ExpenseAccessDeniedException(
					"Acting user " + actorUserId + " is not a party to this settlement"
			);
		}
	}
}
