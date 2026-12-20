package com.circleup.group_service.service;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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

/**
 * Business layer for the invitation lifecycle:
 * create (owner only) -> PENDING -> accept (invitee only) or reject.
 *
 * Accepting an invitation creates a MEMBER membership in the same
 * transaction, so a failure rolls both changes back.
 */
@Service
public class InvitationService {

    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_ACCEPTED = "ACCEPTED";
    public static final String STATUS_DECLINED = "DECLINED";

    private final InvitationRepository invitationRepository;
    private final GroupRepository groupRepository;
    private final GroupMembershipRepository membershipRepository;

    public InvitationService(InvitationRepository invitationRepository,
            GroupRepository groupRepository,
            GroupMembershipRepository membershipRepository) {
        this.invitationRepository = invitationRepository;
        this.groupRepository = groupRepository;
        this.membershipRepository = membershipRepository;
    }

    @Transactional
    public InvitationResponseDTO createInvitation(String groupId, InvitationCreateRequestDTO request) {
        if (!groupRepository.existsById(groupId)) {
            throw new com.circleup.group_service.exception.GroupNotFoundException(groupId);
        }

        boolean inviterIsOwner = membershipRepository
                .findByGroupIdAndUserId(groupId, request.invitedByUserId())
                .map(membership -> GroupService.ROLE_OWNER.equals(membership.getRole()))
                .orElse(false);
        if (!inviterIsOwner) {
            throw new GroupOperationForbiddenException(
                    "Only the group owner may invite members");
        }

        membershipRepository.findByGroupIdAndUserId(groupId, request.inviteeUserId())
                .ifPresent(existing -> {
                    throw new DuplicateInvitationException(
                            "User is already a member of this group");
                });
        invitationRepository
                .findByGroupIdAndInviteeUserIdAndStatus(groupId, request.inviteeUserId(),
                        STATUS_PENDING)
                .ifPresent(existing -> {
                    throw new DuplicateInvitationException(
                            "A pending invitation already exists for this user and group");
                });

        Invitation invitation = new Invitation();
        invitation.setInvitationId(UUID.randomUUID().toString());
        invitation.setGroupId(groupId);
        invitation.setInviteeUserId(request.inviteeUserId());
        invitation.setInvitedByUserId(request.invitedByUserId());
        invitation.setStatus(STATUS_PENDING);
        invitation.setCreatedAt(Instant.now());
        return toResponse(invitationRepository.save(invitation));
    }

    @Transactional(readOnly = true)
    public InvitationResponseDTO getInvitationById(String invitationId) {
        return toResponse(requireInvitation(invitationId));
    }

    @Transactional(readOnly = true)
    public List<InvitationResponseDTO> listInvitationsForUser(String inviteeUserId) {
        return invitationRepository.findByInviteeUserIdOrderByCreatedAtDesc(inviteeUserId)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    public InvitationResponseDTO acceptInvitation(String invitationId,
            InvitationActionRequestDTO request) {
        Invitation invitation = requireInvitation(invitationId);
        requireInvitationCanBeAnsweredBy(invitation, request.actingUserId());

        GroupMembership membership = new GroupMembership();
        membership.setMembershipId(UUID.randomUUID().toString());
        membership.setGroupId(invitation.getGroupId());
        membership.setUserId(invitation.getInviteeUserId());
        membership.setRole(GroupService.ROLE_MEMBER);
        membership.setCreatedAt(Instant.now());
        membershipRepository.save(membership);

        invitation.setStatus(STATUS_ACCEPTED);
        return toResponse(invitationRepository.save(invitation));
    }

    @Transactional
    public InvitationResponseDTO rejectInvitation(String invitationId,
            InvitationActionRequestDTO request) {
        Invitation invitation = requireInvitation(invitationId);
        requireInvitationCanBeAnsweredBy(invitation, request.actingUserId());

        invitation.setStatus(STATUS_DECLINED);
        return toResponse(invitationRepository.save(invitation));
    }

    private void requireInvitationCanBeAnsweredBy(Invitation invitation, String actingUserId) {
        if (!invitation.getInviteeUserId().equals(actingUserId)) {
            throw new InvalidInvitationStateException(
                    "Only the invited user can respond to this invitation");
        }
        if (!STATUS_PENDING.equals(invitation.getStatus())) {
            throw new InvalidInvitationStateException(
                    "Invitation has already been answered");
        }
    }

    private Invitation requireInvitation(String invitationId) {
        return invitationRepository.findById(invitationId)
                .orElseThrow(() -> new InvitationNotFoundException(invitationId));
    }

    private InvitationResponseDTO toResponse(Invitation invitation) {
        return new InvitationResponseDTO(
                invitation.getInvitationId(),
                invitation.getGroupId(),
                invitation.getInviteeUserId(),
                invitation.getInvitedByUserId(),
                invitation.getStatus(),
                invitation.getCreatedAt());
    }
}
