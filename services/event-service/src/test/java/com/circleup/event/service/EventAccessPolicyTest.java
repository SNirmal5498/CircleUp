package com.circleup.event.service;

import com.circleup.event.client.GroupMembershipClient;
import com.circleup.event.client.GroupMembershipUnavailableException;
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
class EventAccessPolicyTest {

	@Mock
	private GroupMembershipClient groupMembershipClient;

	private GroupServiceEventAccessPolicy policy;

	@BeforeEach
	void setUp() {
		policy = new GroupServiceEventAccessPolicy(groupMembershipClient);
	}

	@Test
	void enforcesMembershipForGroupAccessAndPropagatesUnavailable() {
		UUID groupId = UUID.randomUUID();
		UUID memberId = UUID.randomUUID();
		UUID outsiderId = UUID.randomUUID();

		assertThatThrownBy(() -> policy.assertCanAccessGroup(null, groupId))
				.isInstanceOf(EventAccessDeniedException.class);

		when(groupMembershipClient.isGroupMember(groupId, outsiderId)).thenReturn(false);
		assertThatThrownBy(() -> policy.assertCanAccessGroup(outsiderId, groupId))
				.isInstanceOf(EventAccessDeniedException.class);

		when(groupMembershipClient.isGroupMember(groupId, memberId)).thenReturn(true);
		assertThatCode(() -> policy.assertCanAccessGroup(memberId, groupId))
				.doesNotThrowAnyException();

		when(groupMembershipClient.isGroupMember(groupId, memberId))
				.thenThrow(new GroupMembershipUnavailableException("Group Service down"));
		assertThatThrownBy(() -> policy.assertCanAccessGroup(memberId, groupId))
				.isInstanceOf(GroupMembershipUnavailableException.class);
	}

	@Test
	void allowsCreatorOrGroupOwnerToManageEventAndRejectsOtherMembers() {
		UUID groupId = UUID.randomUUID();
		UUID creatorId = UUID.randomUUID();
		UUID ownerId = UUID.randomUUID();
		UUID otherMemberId = UUID.randomUUID();

		when(groupMembershipClient.isGroupMember(groupId, creatorId)).thenReturn(true);
		when(groupMembershipClient.isGroupMember(groupId, ownerId)).thenReturn(true);
		when(groupMembershipClient.isGroupMember(groupId, otherMemberId)).thenReturn(true);
		when(groupMembershipClient.isGroupOwner(groupId, ownerId)).thenReturn(true);
		when(groupMembershipClient.isGroupOwner(groupId, otherMemberId)).thenReturn(false);

		assertThatCode(() -> policy.assertCanManageEvent(creatorId, groupId, creatorId))
				.doesNotThrowAnyException();
		assertThatCode(() -> policy.assertCanManageEvent(ownerId, groupId, creatorId))
				.doesNotThrowAnyException();
		assertThatThrownBy(() -> policy.assertCanManageEvent(otherMemberId, groupId, creatorId))
				.isInstanceOf(EventAccessDeniedException.class);
	}
}
