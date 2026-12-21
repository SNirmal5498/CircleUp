package com.circleup.group_service.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import com.circleup.group_service.dto.GroupCreateRequestDTO;
import com.circleup.group_service.dto.GroupMemberDTO;
import com.circleup.group_service.dto.GroupResponseDTO;
import com.circleup.group_service.dto.GroupSummaryDTO;
import com.circleup.group_service.dto.GroupUpdateRequestDTO;
import com.circleup.group_service.entity.Group;
import com.circleup.group_service.entity.GroupMembership;
import com.circleup.group_service.entity.Invitation;
import com.circleup.group_service.exception.GroupArchivedException;
import com.circleup.group_service.exception.GroupNotFoundException;
import com.circleup.group_service.exception.GroupOperationForbiddenException;
import com.circleup.group_service.exception.InvalidMemberRoleException;
import com.circleup.group_service.exception.LastOwnerException;
import com.circleup.group_service.exception.MemberNotFoundException;
import com.circleup.group_service.repository.GroupMembershipRepository;
import com.circleup.group_service.repository.GroupRepository;
import com.circleup.group_service.repository.InvitationRepository;

class GroupServiceTest {

    private GroupRepository groupRepository;
    private GroupMembershipRepository membershipRepository;
    private InvitationRepository invitationRepository;
    private GroupService groupService;

    @BeforeEach
    void setUp() {
        groupRepository = Mockito.mock(GroupRepository.class);
        membershipRepository = Mockito.mock(GroupMembershipRepository.class);
        invitationRepository = Mockito.mock(InvitationRepository.class);
        groupService = new GroupService(groupRepository, membershipRepository, invitationRepository);
    }

    private Group storedGroup(String groupId, String ownerId, String status) {
        Group group = new Group();
        group.setGroupId(groupId);
        group.setName("Hiking Club");
        group.setDescription("desc");
        group.setCreatedByUserId(ownerId);
        group.setStatus(status);
        group.setCreatedAt(Instant.now());
        return group;
    }

    private GroupMembership membership(String groupId, String userId, String role) {
        GroupMembership m = new GroupMembership();
        m.setMembershipId("m-" + userId);
        m.setGroupId(groupId);
        m.setUserId(userId);
        m.setRole(role);
        m.setCreatedAt(Instant.now());
        return m;
    }

    @Test
    void createGroupUsesAuthenticatedUserIdAndIgnoresSpoofedPayload() {
        when(groupRepository.save(any(Group.class))).thenAnswer(i -> i.getArgument(0));
        when(membershipRepository.save(any(GroupMembership.class))).thenAnswer(i -> i.getArgument(0));

        GroupResponseDTO response = groupService.createGroup(
                new GroupCreateRequestDTO("Hiking Club", "desc", "spoofed-id"), "auth-owner-1");

        assertEquals("auth-owner-1", response.createdByUserId());
        assertEquals("ACTIVE", response.status());
        assertEquals("auth-owner-1", response.members().get(0).userId());
        assertEquals("OWNER", response.members().get(0).role());
    }

    @Test
    void getGroupByIdRejectsNonMemberAndMissingGroup() {
        when(groupRepository.findById("missing")).thenReturn(Optional.empty());
        assertThrows(GroupNotFoundException.class, () -> groupService.getGroupById("missing", "u1"));

        when(groupRepository.findById("g1")).thenReturn(Optional.of(storedGroup("g1", "owner-1", "ACTIVE")));
        when(membershipRepository.existsByGroupIdAndUserId("g1", "stranger")).thenReturn(false);
        assertThrows(GroupOperationForbiddenException.class, () -> groupService.getGroupById("g1", "stranger"));
    }

    @Test
    void listGroupsForMemberFiltersArchivedUnlessRequested() {
        when(membershipRepository.findByUserId("user-1"))
                .thenReturn(List.of(membership("g1", "user-1", "MEMBER"), membership("g2", "user-1", "MEMBER")));
        when(groupRepository.findAllById(List.of("g1", "g2")))
                .thenReturn(List.of(storedGroup("g1", "o1", "ACTIVE"), storedGroup("g2", "o1", "ARCHIVED")));

        List<GroupSummaryDTO> activeOnly = groupService.listGroupsForMember("user-1", false);
        assertEquals(1, activeOnly.size());
        assertEquals("g1", activeOnly.get(0).groupId());

        List<GroupSummaryDTO> all = groupService.listGroupsForMember("user-1", true);
        assertEquals(2, all.size());
    }

    @Test
    void updateGroupRequiresOwnerAndActiveStatus() {
        when(groupRepository.findByIdForUpdate("g1")).thenReturn(Optional.of(storedGroup("g1", "owner-1", "ACTIVE")));
        when(membershipRepository.findByGroupIdAndUserId("g1", "member-1"))
                .thenReturn(Optional.of(membership("g1", "member-1", "MEMBER")));
        assertThrows(GroupOperationForbiddenException.class, () ->
                groupService.updateGroup("g1", new GroupUpdateRequestDTO("New", null, "owner-1"), "member-1"));

        when(groupRepository.findByIdForUpdate("g2")).thenReturn(Optional.of(storedGroup("g2", "owner-1", "ARCHIVED")));
        when(membershipRepository.findByGroupIdAndUserId("g2", "owner-1"))
                .thenReturn(Optional.of(membership("g2", "owner-1", "OWNER")));
        assertThrows(GroupArchivedException.class, () ->
                groupService.updateGroup("g2", new GroupUpdateRequestDTO("New", null), "owner-1"));
        verify(groupRepository, never()).save(any(Group.class));
    }

    @Test
    void archiveGroupSetsArchivedAndCancelsPendingInvitations() {
        Invitation pending = new Invitation();
        pending.setInvitationId("inv-1");
        pending.setGroupId("g1");
        pending.setStatus("PENDING");

        when(groupRepository.findByIdForUpdate("g1")).thenReturn(Optional.of(storedGroup("g1", "owner-1", "ACTIVE")));
        when(membershipRepository.findByGroupIdAndUserId("g1", "owner-1"))
                .thenReturn(Optional.of(membership("g1", "owner-1", "OWNER")));
        when(membershipRepository.findByGroupId("g1"))
                .thenReturn(List.of(membership("g1", "owner-1", "OWNER")));
        when(groupRepository.save(any(Group.class))).thenAnswer(i -> i.getArgument(0));
        when(invitationRepository.findByGroupIdAndStatus("g1", "PENDING")).thenReturn(List.of(pending));

        GroupResponseDTO res = groupService.archiveGroup("g1", "owner-1");

        assertEquals("ARCHIVED", res.status());
        assertNotNull(res.archivedAt());
        assertEquals("CANCELLED", pending.getStatus());
        verify(invitationRepository).saveAll(List.of(pending));
    }

    @Test
    void updateMemberRoleProtectsLastOwnerAndRejectsInvalidRole() {
        when(groupRepository.findByIdForUpdate("g1")).thenReturn(Optional.of(storedGroup("g1", "owner-1", "ACTIVE")));
        when(membershipRepository.findByGroupIdAndUserId("g1", "owner-1"))
                .thenReturn(Optional.of(membership("g1", "owner-1", "OWNER")));
        when(membershipRepository.countByGroupIdAndRole("g1", "OWNER")).thenReturn(1L);

        assertThrows(InvalidMemberRoleException.class, () ->
                groupService.updateMemberRole("g1", "owner-1", "SUPERUSER", "owner-1"));
        assertThrows(LastOwnerException.class, () ->
                groupService.updateMemberRole("g1", "owner-1", "MEMBER", "owner-1"));

        when(membershipRepository.findByGroupIdAndUserId("g1", "m1"))
                .thenReturn(Optional.of(membership("g1", "m1", "MEMBER")));
        when(membershipRepository.save(any(GroupMembership.class))).thenAnswer(i -> i.getArgument(0));
        GroupMemberDTO promoted = groupService.updateMemberRole("g1", "m1", "OWNER", "owner-1");
        assertEquals("OWNER", promoted.role());
    }

    @Test
    void removeMemberAndLeaveProtectLastOwner() {
        when(groupRepository.findByIdForUpdate("g1")).thenReturn(Optional.of(storedGroup("g1", "owner-1", "ACTIVE")));
        when(membershipRepository.findByGroupIdAndUserId("g1", "owner-1"))
                .thenReturn(Optional.of(membership("g1", "owner-1", "OWNER")));
        when(membershipRepository.countByGroupIdAndRole("g1", "OWNER")).thenReturn(1L);

        assertThrows(LastOwnerException.class, () -> groupService.removeMember("g1", "owner-1", "owner-1"));
        assertThrows(LastOwnerException.class, () -> groupService.leaveGroup("g1", "owner-1"));

        when(membershipRepository.findByGroupIdAndUserId("g1", "missing")).thenReturn(Optional.empty());
        assertThrows(MemberNotFoundException.class, () -> groupService.removeMember("g1", "missing", "owner-1"));

        GroupMembership regular = membership("g1", "m1", "MEMBER");
        when(membershipRepository.findByGroupIdAndUserId("g1", "m1")).thenReturn(Optional.of(regular));
        groupService.leaveGroup("g1", "m1");
        verify(membershipRepository).delete(regular);
    }
}
