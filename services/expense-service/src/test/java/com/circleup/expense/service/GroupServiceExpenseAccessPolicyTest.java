package com.circleup.expense.service;

import com.circleup.expense.client.GroupMembershipClient;
import com.circleup.expense.client.GroupMembershipUnavailableException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GroupServiceExpenseAccessPolicyTest {

	@Mock
	private GroupMembershipClient groupMembershipClient;

	private GroupServiceExpenseAccessPolicy policy;

	@BeforeEach
	void setUp() {
		policy = new GroupServiceExpenseAccessPolicy(groupMembershipClient);
	}

	@Test
	void rejectsNullActorAndNonMembersWhilePermittingVerifiedMembers() {
		UUID groupId = UUID.randomUUID();
		UUID memberId = UUID.randomUUID();
		UUID outsiderId = UUID.randomUUID();

		assertThatThrownBy(() -> policy.assertCanAccessGroup(null, groupId))
				.isInstanceOf(ExpenseAccessDeniedException.class);

		when(groupMembershipClient.isGroupMember(groupId, outsiderId)).thenReturn(false);
		assertThatThrownBy(() -> policy.assertCanAccessGroup(outsiderId, groupId))
				.isInstanceOf(ExpenseAccessDeniedException.class);

		when(groupMembershipClient.isGroupMember(groupId, memberId)).thenReturn(true);
		assertThatCode(() -> policy.assertCanAccessGroup(memberId, groupId))
				.doesNotThrowAnyException();
	}

	@Test
	void propagatesGroupMembershipUnavailableFailure() {
		UUID groupId = UUID.randomUUID();
		UUID userId = UUID.randomUUID();
		when(groupMembershipClient.isGroupMember(groupId, userId))
				.thenThrow(new GroupMembershipUnavailableException("Group Service down"));

		assertThatThrownBy(() -> policy.assertCanAccessGroup(userId, groupId))
				.isInstanceOf(GroupMembershipUnavailableException.class);
	}

	@Test
	void enforcesMembershipAndPartyParticipationForSettlements() {
		UUID groupId = UUID.randomUUID();
		UUID debtor = UUID.randomUUID();
		UUID creditor = UUID.randomUUID();
		UUID thirdPartyMember = UUID.randomUUID();

		when(groupMembershipClient.isGroupMember(groupId, debtor)).thenReturn(true);
		when(groupMembershipClient.isGroupMember(groupId, thirdPartyMember)).thenReturn(true);

		assertThatCode(() -> policy.assertCanRecordSettlement(debtor, groupId, debtor, creditor))
				.doesNotThrowAnyException();

		assertThatThrownBy(() -> policy.assertCanRecordSettlement(thirdPartyMember, groupId, debtor, creditor))
				.isInstanceOf(ExpenseAccessDeniedException.class);
	}
}
