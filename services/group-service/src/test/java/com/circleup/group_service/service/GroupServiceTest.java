package com.circleup.group_service.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import com.circleup.group_service.dto.GroupCreateRequestDTO;
import com.circleup.group_service.dto.GroupResponseDTO;
import com.circleup.group_service.dto.GroupSummaryDTO;
import com.circleup.group_service.dto.GroupUpdateRequestDTO;
import com.circleup.group_service.entity.Group;
import com.circleup.group_service.entity.GroupMembership;
import com.circleup.group_service.exception.GroupNotFoundException;
import com.circleup.group_service.exception.GroupOperationForbiddenException;
import com.circleup.group_service.repository.GroupMembershipRepository;
import com.circleup.group_service.repository.GroupRepository;

/** Unit tests for group business rules with mocked repositories. */
class GroupServiceTest {

    private GroupRepository groupRepository;
    private GroupMembershipRepository membershipRepository;
    private GroupService groupService;

    @BeforeEach
    void setUp() {
        groupRepository = Mockito.mock(GroupRepository.class);
        membershipRepository = Mockito.mock(GroupMembershipRepository.class);
        groupService = new GroupService(groupRepository, membershipRepository);
    }

    private Group storedGroup(String groupId, String ownerId) {
        Group group = new Group();
        group.setGroupId(groupId);
        group.setName("Hiking Club");
        group.setDescription("desc");
        group.setCreatedByUserId(ownerId);
        return group;
    }

    private GroupMembership membership(String groupId, String userId, String role) {
        GroupMembership membership = new GroupMembership();
        membership.setMembershipId("m-" + userId);
        membership.setGroupId(groupId);
        membership.setUserId(userId);
        membership.setRole(role);
        return membership;
    }

    @Test
    void createGroupAlsoPersistsOwnerMembership() {
        when(groupRepository.save(any(Group.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(membershipRepository.save(any(GroupMembership.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        GroupResponseDTO response = groupService.createGroup(
                new GroupCreateRequestDTO("Hiking Club", "desc", "owner-1"));

        assertEquals("Hiking Club", response.name());
        verify(membershipRepository).save(any(GroupMembership.class));
    }

    @Test
    void getGroupByIdThrowsWhenMissing() {
        when(groupRepository.findById("missing")).thenReturn(Optional.empty());

        assertThrows(GroupNotFoundException.class, () -> groupService.getGroupById("missing"));
    }

    @Test
    void listGroupsForMemberReturnsSummaries() {
        GroupMembership membership = membership("g1", "user-1", "MEMBER");
        when(membershipRepository.findByUserId("user-1")).thenReturn(List.of(membership));
        when(groupRepository.findAllById(List.of("g1")))
                .thenReturn(List.of(storedGroup("g1", "owner-9")));

        List<GroupSummaryDTO> summaries = groupService.listGroupsForMember("user-1");

        assertEquals(1, summaries.size());
        assertEquals("g1", summaries.get(0).groupId());
    }

    @Test
    void updateGroupAppliesFieldsWhenCallerIsOwner() {
        when(groupRepository.findById("g1")).thenReturn(Optional.of(storedGroup("g1", "owner-1")));
        when(membershipRepository.findByGroupIdAndUserId("g1", "owner-1"))
                .thenReturn(Optional.of(membership("g1", "owner-1", "OWNER")));
        when(membershipRepository.findByGroupId("g1"))
                .thenReturn(List.of(membership("g1", "owner-1", "OWNER")));
        when(groupRepository.save(any(Group.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        GroupResponseDTO response = groupService.updateGroup("g1",
                new GroupUpdateRequestDTO("New Name", null, "owner-1"));

        assertEquals("New Name", response.name());
        assertEquals("desc", response.description(), "Null field must stay unchanged");
    }

    @Test
    void updateGroupRejectsNonOwnerCaller() {
        when(groupRepository.findById("g1")).thenReturn(Optional.of(storedGroup("g1", "owner-1")));
        when(membershipRepository.findByGroupIdAndUserId("g1", "member-1"))
                .thenReturn(Optional.of(membership("g1", "member-1", "MEMBER")));

        assertThrows(GroupOperationForbiddenException.class, () -> groupService.updateGroup("g1",
                new GroupUpdateRequestDTO("New Name", null, "member-1")));
        verify(groupRepository, never()).save(any(Group.class));
    }

    @Test
    void updateGroupRejectsUnknownCaller() {
        when(groupRepository.findById("g1")).thenReturn(Optional.of(storedGroup("g1", "owner-1")));
        when(membershipRepository.findByGroupIdAndUserId("g1", "stranger"))
                .thenReturn(Optional.empty());

        assertThrows(GroupOperationForbiddenException.class, () -> groupService.updateGroup("g1",
                new GroupUpdateRequestDTO("New Name", null, "stranger")));
    }
}
