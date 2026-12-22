package com.circleup.expense.service;

import com.circleup.expense.client.GroupMembershipClient;
import org.springframework.stereotype.Component;

import java.util.Objects;
import java.util.UUID;

/**
 * Enforces mandatory authenticated actor identity and Group Service membership verification
 * for all expense, balance, and settlement operations.
 */
@Component
public class GroupServiceExpenseAccessPolicy implements ExpenseAccessPolicy {

	private final GroupMembershipClient groupMembershipClient;

	public GroupServiceExpenseAccessPolicy(GroupMembershipClient groupMembershipClient) {
		this.groupMembershipClient = Objects.requireNonNull(
				groupMembershipClient, "groupMembershipClient must not be null"
		);
	}

	@Override
	public void assertCanAccessGroup(UUID actorUserId, UUID groupId) {
		Objects.requireNonNull(groupId, "Group ID must not be null");
		if (actorUserId == null) {
			throw new ExpenseAccessDeniedException("Authenticated user identity is required");
		}
		if (!groupMembershipClient.isGroupMember(groupId, actorUserId)) {
			throw new ExpenseAccessDeniedException(
					"User " + actorUserId + " is not a member of group " + groupId
			);
		}
	}

	@Override
	public void assertCanRecordSettlement(UUID actorUserId, UUID groupId, UUID fromUserId, UUID toUserId) {
		Objects.requireNonNull(groupId, "Group ID must not be null");
		Objects.requireNonNull(fromUserId, "From user ID must not be null");
		Objects.requireNonNull(toUserId, "To user ID must not be null");
		assertCanAccessGroup(actorUserId, groupId);

		if (!actorUserId.equals(fromUserId) && !actorUserId.equals(toUserId)) {
			throw new ExpenseAccessDeniedException(
					"Acting user " + actorUserId + " is not a party to this settlement"
			);
		}
	}
}
