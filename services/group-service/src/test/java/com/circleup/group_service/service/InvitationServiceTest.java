package com.circleup.group_service.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.mockito.Mockito;

import com.circleup.group_service.dto.InvitationCreateRequestDTO;
import com.circleup.group_service.dto.InvitationResponseDTO;
import com.circleup.group_service.entity.Group;
import com.circleup.group_service.entity.GroupMembership;
import com.circleup.group_service.entity.Invitation;
import com.circleup.group_service.exception.DuplicateInvitationException;
import com.circleup.group_service.exception.GroupArchivedException;
import com.circleup.group_service.exception.GroupOperationForbiddenException;
import com.circleup.group_service.exception.InvalidInvitationStateException;
import com.circleup.group_service.exception.UserServiceUnavailableException;
import com.circleup.group_service.repository.GroupMembershipRepository;
import com.circleup.group_service.repository.GroupRepository;
import com.circleup.group_service.repository.InvitationRepository;

class InvitationServiceTest {

    private InvitationRepository invitationRepository;
    private GroupRepository groupRepository;
    private GroupMembershipRepository membershipRepository;
    private InvitationService invitationService;

    @BeforeEach
    void setUp() {
        invitationRepository = Mockito.mock(InvitationRepository.class);
        groupRepository = Mockito.mock(GroupRepository.class);
        membershipRepository = Mockito.mock(GroupMembershipRepository.class);
        invitationService = new InvitationService(invitationRepository, groupRepository, membershipRepository);
    }

    private Group group(String groupId, String status) {
        return group(groupId, "Group " + groupId, status);
    }

    private Group group(String groupId, String name, String status) {
        Group g = new Group();
        g.setGroupId(groupId);
        g.setName(name);
        g.setStatus(status);
        return g;
    }

    private GroupMembership membership(String groupId, String userId, String role) {
        GroupMembership m = new GroupMembership();
        m.setMembershipId("m-" + userId);
        m.setGroupId(groupId);
        m.setUserId(userId);
        m.setRole(role);
        return m;
    }

    private Invitation pendingInvitation(String id, String groupId, String inviteeId) {
        Invitation i = new Invitation();
        i.setInvitationId(id);
        i.setGroupId(groupId);
        i.setInviteeUserId(inviteeId);
        i.setInvitedByUserId("owner-1");
        i.setStatus("PENDING");
        i.setCreatedAt(Instant.now());
        return i;
    }

    private void stubLocked(Invitation inv, Group grp) {
        when(invitationRepository.findGroupIdById(inv.getInvitationId())).thenReturn(Optional.of(grp.getGroupId()));
        when(groupRepository.findByIdForUpdate(grp.getGroupId())).thenReturn(Optional.of(grp));
        when(invitationRepository.findByIdForUpdate(inv.getInvitationId())).thenReturn(Optional.of(inv));
    }

    @Test
    void createInvitationUsesAuthenticatedCallerAndBlocksDuplicatesAndMembers() {
        when(groupRepository.findByIdForUpdate("g1")).thenReturn(Optional.of(group("g1", "ACTIVE")));
        when(membershipRepository.findByGroupIdAndUserId("g1", "owner-1"))
                .thenReturn(Optional.of(membership("g1", "owner-1", "OWNER")));
        when(membershipRepository.findByGroupIdAndUserId("g1", "u2")).thenReturn(Optional.empty());
        when(invitationRepository.findByGroupIdAndInviteeUserIdAndStatus("g1", "u2", "PENDING"))
                .thenReturn(Optional.empty());
        when(invitationRepository.save(any(Invitation.class))).thenAnswer(i -> i.getArgument(0));

        InvitationResponseDTO created = invitationService.createInvitation(
                "g1", new InvitationCreateRequestDTO("u2", "spoofed"), "owner-1");
        assertEquals("owner-1", created.invitedByUserId());
        assertEquals("PENDING", created.status());

        when(membershipRepository.findByGroupIdAndUserId("g1", "u3"))
                .thenReturn(Optional.of(membership("g1", "u3", "MEMBER")));
        assertThrows(DuplicateInvitationException.class, () ->
                invitationService.createInvitation("g1", new InvitationCreateRequestDTO("u3"), "owner-1"));

        when(invitationRepository.findByGroupIdAndInviteeUserIdAndStatus("g1", "u2", "PENDING"))
                .thenReturn(Optional.of(pendingInvitation("inv-1", "g1", "u2")));
        assertThrows(DuplicateInvitationException.class, () ->
                invitationService.createInvitation("g1", new InvitationCreateRequestDTO("u2"), "owner-1"));
    }

    @Test
    void acceptInvitationLocksGroupThenInvitationAndCreatesMembershipAtomically() {
        Invitation inv = pendingInvitation("inv-1", "g1", "u2");
        Group g = group("g1", "ACTIVE");
        stubLocked(inv, g);
        when(membershipRepository.existsByGroupIdAndUserId("g1", "u2")).thenReturn(false);
        when(invitationRepository.save(any(Invitation.class))).thenAnswer(i -> i.getArgument(0));

        InvitationResponseDTO accepted = invitationService.acceptInvitation("inv-1", "u2");
        assertEquals("ACCEPTED", accepted.status());
        verify(membershipRepository).save(any(GroupMembership.class));

        InOrder order = inOrder(groupRepository, invitationRepository);
        order.verify(groupRepository).findByIdForUpdate("g1");
        order.verify(invitationRepository).findByIdForUpdate("inv-1");

        // Second accept fails cleanly
        assertThrows(InvalidInvitationStateException.class, () ->
                invitationService.acceptInvitation("inv-1", "u2"));
    }

    @Test
    void acceptInvitationBlocksArchivedGroupAndWrongUser() {
        Invitation inv = pendingInvitation("inv-1", "g1", "u2");
        stubLocked(inv, group("g1", "ARCHIVED"));

        assertThrows(GroupOperationForbiddenException.class, () ->
                invitationService.acceptInvitation("inv-1", "stranger"));
        assertThrows(GroupArchivedException.class, () ->
                invitationService.acceptInvitation("inv-1", "u2"));
    }

    @Test
    void rejectAndCancelLockGroupThenInvitationAndBlockRepeatedTransitions() {
        Invitation inv1 = pendingInvitation("inv-1", "g1", "u2");
        stubLocked(inv1, group("g1", "ACTIVE"));
        when(invitationRepository.save(any(Invitation.class))).thenAnswer(i -> i.getArgument(0));

        InvitationResponseDTO rejected = invitationService.rejectInvitation("inv-1", "u2");
        assertEquals("DECLINED", rejected.status());
        assertThrows(InvalidInvitationStateException.class, () ->
                invitationService.rejectInvitation("inv-1", "u2"));

        Invitation inv2 = pendingInvitation("inv-2", "g1", "u3");
        stubLocked(inv2, group("g1", "ACTIVE"));
        when(membershipRepository.findByGroupIdAndUserId("g1", "owner-1"))
                .thenReturn(Optional.of(membership("g1", "owner-1", "OWNER")));
        when(membershipRepository.findByGroupIdAndUserId("g1", "u3"))
                .thenReturn(Optional.of(membership("g1", "u3", "MEMBER")));

        assertThrows(GroupOperationForbiddenException.class, () ->
                invitationService.cancelInvitation("inv-2", "u3"));
        InvitationResponseDTO cancelled = invitationService.cancelInvitation("inv-2", "owner-1");
        assertEquals("CANCELLED", cancelled.status());
        assertThrows(InvalidInvitationStateException.class, () ->
                invitationService.cancelInvitation("inv-2", "owner-1"));

        InOrder order = inOrder(groupRepository, invitationRepository);
        order.verify(groupRepository).findByIdForUpdate("g1");
        order.verify(invitationRepository).findByIdForUpdate("inv-2");
    }

    @Test
    void getInvitationByIdRestrictsAccessToInviteeOrOwner() {
        when(invitationRepository.findById("inv-1"))
                .thenReturn(Optional.of(pendingInvitation("inv-1", "g1", "u2")));
        when(groupRepository.findById("g1")).thenReturn(Optional.of(group("g1", "Weekend Friends", "ACTIVE")));
        when(membershipRepository.findByGroupIdAndUserId("g1", "stranger")).thenReturn(Optional.empty());

        assertThrows(GroupOperationForbiddenException.class, () ->
                invitationService.getInvitationById("inv-1", "stranger"));
        InvitationResponseDTO fetched = invitationService.getInvitationById("inv-1", "u2");
        assertEquals("inv-1", fetched.invitationId());
        assertEquals("Weekend Friends", fetched.groupName());
    }

    @Test
    void listInvitationsForUserBatchLoadsGroupNamesAndInviterNamesWithoutNPlusOne() {
        com.circleup.group_service.client.UserDirectoryClient dir =
                Mockito.mock(com.circleup.group_service.client.UserDirectoryClient.class);
        InvitationService serviceWithDir = new InvitationService(
                invitationRepository,
                groupRepository,
                membershipRepository,
                dir,
                java.time.Duration.ofDays(7),
                false,
                java.time.Clock.systemUTC());

        Invitation inv1 = pendingInvitation("inv-1", "g1", "u2");
        inv1.setInvitedByUserId("owner-1");
        Invitation inv2 = pendingInvitation("inv-2", "g1", "u2");
        inv2.setInvitedByUserId("owner-1");
        Invitation inv3 = pendingInvitation("inv-3", "g2", "u2");
        inv3.setInvitedByUserId("owner-2");
        when(invitationRepository.findByInviteeUserIdOrderByCreatedAtDesc("u2"))
                .thenReturn(List.of(inv1, inv2, inv3));
        when(groupRepository.findAllById(Set.of("g1", "g2")))
                .thenReturn(List.of(
                        group("g1", "Weekend Friends", "ACTIVE"),
                        group("g2", "Book Club", "ACTIVE")));
        when(dir.findDisplayNamesByUserIds(Set.of("owner-1", "owner-2")))
                .thenReturn(Map.of("owner-1", "Alice Owner"));

        List<InvitationResponseDTO> results = serviceWithDir.listInvitationsForUser("u2", null);

        assertEquals(3, results.size());
        assertEquals("Weekend Friends", results.get(0).groupName());
        assertEquals("Alice Owner", results.get(0).inviterName());
        assertEquals("Weekend Friends", results.get(1).groupName());
        assertEquals("Alice Owner", results.get(1).inviterName());
        assertEquals("Book Club", results.get(2).groupName());
        assertEquals(null, results.get(2).inviterName());
        verify(groupRepository).findAllById(Set.of("g1", "g2"));
        verify(groupRepository, never()).findById(any());
        verify(dir).findDisplayNamesByUserIds(Set.of("owner-1", "owner-2"));
    }

    @Test
    void expiredInvitationCannotBeAcceptedAndValidInvitationSetsExpiry() {
        java.time.Instant fixedNow = Instant.parse("2026-12-21T12:00:00Z");
        java.time.Clock fixedClock = java.time.Clock.fixed(fixedNow, java.time.ZoneOffset.UTC);
        com.circleup.group_service.client.UserDirectoryClient dir =
                Mockito.mock(com.circleup.group_service.client.UserDirectoryClient.class);

        InvitationService expiringService = new InvitationService(
                invitationRepository,
                groupRepository,
                membershipRepository,
                dir,
                java.time.Duration.ofDays(7),
                true,
                fixedClock);

        when(groupRepository.findById("g1")).thenReturn(Optional.of(group("g1", "ACTIVE")));
        when(groupRepository.findByIdForUpdate("g1")).thenReturn(Optional.of(group("g1", "ACTIVE")));
        when(membershipRepository.findByGroupIdAndUserId("g1", "owner-1"))
                .thenReturn(Optional.of(membership("g1", "owner-1", "OWNER")));
        when(membershipRepository.findByGroupIdAndUserId("g1", "missing-u")).thenReturn(Optional.empty());
        when(invitationRepository.findByGroupIdAndInviteeUserIdAndStatus("g1", "missing-u", "PENDING"))
                .thenReturn(Optional.empty());
        when(dir.userExists("missing-u")).thenReturn(false);

        assertThrows(IllegalArgumentException.class, () ->
                expiringService.createInvitation("g1", new InvitationCreateRequestDTO("missing-u"), "owner-1"));
        verify(groupRepository, never()).findByIdForUpdate("g1");

        when(dir.userExists("valid-u")).thenReturn(true);
        when(membershipRepository.findByGroupIdAndUserId("g1", "valid-u")).thenReturn(Optional.empty());
        when(invitationRepository.findByGroupIdAndInviteeUserIdAndStatus("g1", "valid-u", "PENDING"))
                .thenReturn(Optional.empty());
        when(invitationRepository.save(any(Invitation.class))).thenAnswer(i -> i.getArgument(0));

        InvitationResponseDTO created = expiringService.createInvitation(
                "g1", new InvitationCreateRequestDTO("valid-u"), "owner-1");
        assertEquals(fixedNow.plus(java.time.Duration.ofDays(7)), created.expiresAt());

        InOrder createOrder = inOrder(groupRepository, dir, invitationRepository);
        createOrder.verify(groupRepository).findById("g1");
        createOrder.verify(dir).userExists("valid-u");
        createOrder.verify(groupRepository).findByIdForUpdate("g1");
        createOrder.verify(invitationRepository).save(any(Invitation.class));

        Invitation expired = pendingInvitation("inv-exp", "g1", "valid-u");
        expired.setExpiresAt(fixedNow.minusSeconds(1));
        stubLocked(expired, group("g1", "ACTIVE"));

        assertThrows(InvalidInvitationStateException.class, () ->
                expiringService.acceptInvitation("inv-exp", "valid-u"));

        Invitation legacyNullExpiry = pendingInvitation("inv-legacy", "g1", "valid-u");
        legacyNullExpiry.setExpiresAt(null);
        stubLocked(legacyNullExpiry, group("g1", "ACTIVE"));
        when(membershipRepository.existsByGroupIdAndUserId("g1", "valid-u")).thenReturn(false);
        assertEquals("ACCEPTED", expiringService.acceptInvitation("inv-legacy", "valid-u").status());
    }

    @Test
    void createInvitationRejectsNonOwnerAndUserServiceOutageWithoutAcquiringLock() {
        com.circleup.group_service.client.UserDirectoryClient dir =
                Mockito.mock(com.circleup.group_service.client.UserDirectoryClient.class);
        InvitationService verifyingService = new InvitationService(
                invitationRepository,
                groupRepository,
                membershipRepository,
                dir,
                java.time.Duration.ofDays(7),
                true,
                java.time.Clock.systemUTC());

        when(groupRepository.findById("g1")).thenReturn(Optional.of(group("g1", "ACTIVE")));
        when(membershipRepository.findByGroupIdAndUserId("g1", "member-1"))
                .thenReturn(Optional.of(membership("g1", "member-1", "MEMBER")));

        assertThrows(GroupOperationForbiddenException.class, () ->
                verifyingService.createInvitation("g1", new InvitationCreateRequestDTO("u2"), "member-1"));
        verify(dir, never()).userExists(any());
        verify(groupRepository, never()).findByIdForUpdate("g1");

        when(membershipRepository.findByGroupIdAndUserId("g1", "owner-1"))
                .thenReturn(Optional.of(membership("g1", "owner-1", "OWNER")));
        when(membershipRepository.findByGroupIdAndUserId("g1", "u2")).thenReturn(Optional.empty());
        when(invitationRepository.findByGroupIdAndInviteeUserIdAndStatus("g1", "u2", "PENDING"))
                .thenReturn(Optional.empty());
        when(dir.userExists("u2")).thenThrow(new UserServiceUnavailableException("down"));

        assertThrows(UserServiceUnavailableException.class, () ->
                verifyingService.createInvitation("g1", new InvitationCreateRequestDTO("u2"), "owner-1"));
        verify(groupRepository, never()).findByIdForUpdate("g1");
        verify(invitationRepository, never()).save(any());
    }

    @Test
    void createInvitationRevalidatesGroupStateAndOwnershipAfterExternalHttpCheck() {
        com.circleup.group_service.client.UserDirectoryClient dir =
                Mockito.mock(com.circleup.group_service.client.UserDirectoryClient.class);
        InvitationService verifyingService = new InvitationService(
                invitationRepository,
                groupRepository,
                membershipRepository,
                dir,
                java.time.Duration.ofDays(7),
                true,
                java.time.Clock.systemUTC());

        when(groupRepository.findById("g1")).thenReturn(Optional.of(group("g1", "ACTIVE")));
        when(membershipRepository.findByGroupIdAndUserId("g1", "owner-1"))
                .thenReturn(Optional.of(membership("g1", "owner-1", "OWNER")));
        when(membershipRepository.findByGroupIdAndUserId("g1", "u2")).thenReturn(Optional.empty());
        when(invitationRepository.findByGroupIdAndInviteeUserIdAndStatus("g1", "u2", "PENDING"))
                .thenReturn(Optional.empty());
        when(dir.userExists("u2")).thenReturn(true);

        // Group becomes ARCHIVED while HTTP validation is in flight
        when(groupRepository.findByIdForUpdate("g1")).thenReturn(Optional.of(group("g1", "ARCHIVED")));
        assertThrows(GroupArchivedException.class, () ->
                verifyingService.createInvitation("g1", new InvitationCreateRequestDTO("u2"), "owner-1"));
        verify(invitationRepository, never()).save(any());

        // Caller is demoted from OWNER to MEMBER while HTTP validation is in flight
        when(groupRepository.findByIdForUpdate("g1")).thenReturn(Optional.of(group("g1", "ACTIVE")));
        when(membershipRepository.findByGroupIdAndUserId("g1", "owner-1"))
                .thenReturn(Optional.of(membership("g1", "owner-1", "OWNER")))
                .thenReturn(Optional.of(membership("g1", "owner-1", "MEMBER")));
        assertThrows(GroupOperationForbiddenException.class, () ->
                verifyingService.createInvitation("g1", new InvitationCreateRequestDTO("u2"), "owner-1"));
        verify(invitationRepository, never()).save(any());
    }
}
