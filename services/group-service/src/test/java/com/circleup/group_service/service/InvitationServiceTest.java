package com.circleup.group_service.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import com.circleup.group_service.dto.InvitationActionRequestDTO;
import com.circleup.group_service.dto.InvitationCreateRequestDTO;
import com.circleup.group_service.dto.InvitationResponseDTO;
import com.circleup.group_service.entity.GroupMembership;
import com.circleup.group_service.entity.Invitation;
import com.circleup.group_service.exception.DuplicateInvitationException;
import com.circleup.group_service.exception.GroupOperationForbiddenException;
import com.circleup.group_service.exception.InvalidInvitationStateException;
import com.circleup.group_service.exception.InvitationNotFoundException;
import com.circleup.group_service.repository.GroupMembershipRepository;
import com.circleup.group_service.repository.GroupRepository;
import com.circleup.group_service.repository.InvitationRepository;

/** Unit tests for the invitation lifecycle rules with mocked repositories. */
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
        invitationService = new InvitationService(invitationRepository, groupRepository,
                membershipRepository);
    }

    private Invitation pendingInvitation(String invitationId, String invitee) {
        Invitation invitation = new Invitation();
        invitation.setInvitationId(invitationId);
        invitation.setGroupId("g1");
        invitation.setInviteeUserId(invitee);
        invitation.setInvitedByUserId("owner-1");
        invitation.setStatus(InvitationService.STATUS_PENDING);
        return invitation;
    }

    private GroupMembership ownerMembership() {
        GroupMembership membership = new GroupMembership();
        membership.setGroupId("g1");
        membership.setUserId("owner-1");
        membership.setRole(GroupService.ROLE_OWNER);
        return membership;
    }

    @Test
    void ownerCanCreatePendingInvitation() {
        when(groupRepository.existsById("g1")).thenReturn(true);
        when(membershipRepository.findByGroupIdAndUserId("g1", "owner-1"))
                .thenReturn(Optional.of(ownerMembership()));
        when(membershipRepository.findByGroupIdAndUserId("g1", "invitee-1"))
                .thenReturn(Optional.empty());
        when(invitationRepository.findByGroupIdAndInviteeUserIdAndStatus(
                "g1", "invitee-1", InvitationService.STATUS_PENDING))
                .thenReturn(Optional.empty());
        when(invitationRepository.save(any(Invitation.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        InvitationResponseDTO response = invitationService.createInvitation("g1",
                new InvitationCreateRequestDTO("invitee-1", "owner-1"));

        assertEquals(InvitationService.STATUS_PENDING, response.status());
    }

    @Test
    void nonOwnerCannotCreateInvitation() {
        when(groupRepository.existsById("g1")).thenReturn(true);
        when(membershipRepository.findByGroupIdAndUserId("g1", "member-1"))
                .thenReturn(Optional.empty());

        assertThrows(GroupOperationForbiddenException.class, () -> invitationService
                .createInvitation("g1", new InvitationCreateRequestDTO("invitee-1", "member-1")));
        verify(invitationRepository, never()).save(any(Invitation.class));
    }

    @Test
    void duplicatePendingInvitationIsRejected() {
        when(groupRepository.existsById("g1")).thenReturn(true);
        when(membershipRepository.findByGroupIdAndUserId("g1", "owner-1"))
                .thenReturn(Optional.of(ownerMembership()));
        when(membershipRepository.findByGroupIdAndUserId("g1", "invitee-1"))
                .thenReturn(Optional.empty());
        when(invitationRepository.findByGroupIdAndInviteeUserIdAndStatus(
                "g1", "invitee-1", InvitationService.STATUS_PENDING))
                .thenReturn(Optional.of(pendingInvitation("i-existing", "invitee-1")));

        assertThrows(DuplicateInvitationException.class, () -> invitationService
                .createInvitation("g1", new InvitationCreateRequestDTO("invitee-1", "owner-1")));
    }

    @Test
    void memberOfGroupCannotBeReinvited() {
        when(groupRepository.existsById("g1")).thenReturn(true);
        when(membershipRepository.findByGroupIdAndUserId("g1", "owner-1"))
                .thenReturn(Optional.of(ownerMembership()));
        GroupMembership existingMember = new GroupMembership();
        existingMember.setGroupId("g1");
        existingMember.setUserId("invitee-1");
        existingMember.setRole(GroupService.ROLE_MEMBER);
        when(membershipRepository.findByGroupIdAndUserId("g1", "invitee-1"))
                .thenReturn(Optional.of(existingMember));

        assertThrows(DuplicateInvitationException.class, () -> invitationService
                .createInvitation("g1", new InvitationCreateRequestDTO("invitee-1", "owner-1")));
    }

    @Test
    void acceptInvitationCreatesMemberMembershipAndMarksAccepted() {
        when(invitationRepository.findById("i1"))
                .thenReturn(Optional.of(pendingInvitation("i1", "invitee-1")));
        when(membershipRepository.save(any(GroupMembership.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(invitationRepository.save(any(Invitation.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        InvitationResponseDTO response = invitationService.acceptInvitation("i1",
                new InvitationActionRequestDTO("invitee-1"));

        assertEquals(InvitationService.STATUS_ACCEPTED, response.status());
        verify(membershipRepository).save(any(GroupMembership.class));
    }

    @Test
    void acceptInvitationRejectedForWrongUser() {
        when(invitationRepository.findById("i1"))
                .thenReturn(Optional.of(pendingInvitation("i1", "invitee-1")));

        assertThrows(InvalidInvitationStateException.class, () -> invitationService
                .acceptInvitation("i1", new InvitationActionRequestDTO("someone-else")));
        verify(membershipRepository, never()).save(any(GroupMembership.class));
    }

    @Test
    void acceptInvitationRejectedWhenAlreadyAnswered() {
        Invitation accepted = pendingInvitation("i1", "invitee-1");
        accepted.setStatus(InvitationService.STATUS_ACCEPTED);
        when(invitationRepository.findById("i1")).thenReturn(Optional.of(accepted));

        assertThrows(InvalidInvitationStateException.class, () -> invitationService
                .acceptInvitation("i1", new InvitationActionRequestDTO("invitee-1")));
    }

    @Test
    void rejectInvitationMarksDeclinedWithoutMembership() {
        when(invitationRepository.findById("i1"))
                .thenReturn(Optional.of(pendingInvitation("i1", "invitee-1")));
        when(invitationRepository.save(any(Invitation.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        InvitationResponseDTO response = invitationService.rejectInvitation("i1",
                new InvitationActionRequestDTO("invitee-1"));

        assertEquals(InvitationService.STATUS_DECLINED, response.status());
        verify(membershipRepository, never()).save(any(GroupMembership.class));
    }

    @Test
    void unknownInvitationThrowsNotFound() {
        when(invitationRepository.findById("missing")).thenReturn(Optional.empty());

        assertThrows(InvitationNotFoundException.class, () -> invitationService
                .getInvitationById("missing"));
    }
}
