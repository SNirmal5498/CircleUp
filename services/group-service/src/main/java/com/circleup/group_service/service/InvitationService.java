package com.circleup.group_service.service;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.circleup.group_service.dto.InvitationCreateRequestDTO;
import com.circleup.group_service.dto.InvitationResponseDTO;
import com.circleup.group_service.entity.Group;
import com.circleup.group_service.entity.GroupMembership;
import com.circleup.group_service.entity.Invitation;
import com.circleup.group_service.exception.DuplicateInvitationException;
import com.circleup.group_service.exception.GroupArchivedException;
import com.circleup.group_service.exception.GroupNotFoundException;
import com.circleup.group_service.exception.GroupOperationForbiddenException;
import com.circleup.group_service.exception.InvalidInvitationStateException;
import com.circleup.group_service.exception.InvitationNotFoundException;
import com.circleup.group_service.repository.GroupMembershipRepository;
import com.circleup.group_service.repository.GroupRepository;
import com.circleup.group_service.repository.InvitationRepository;

/**
 * Business layer for the invitation lifecycle:
 * PENDING -> ACCEPTED (atomic MEMBER creation), DECLINED, or CANCELLED.
 * All caller identities must come from the validated JWT subject.
 */
@Service
public class InvitationService {

    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_ACCEPTED = "ACCEPTED";
    public static final String STATUS_DECLINED = "DECLINED";
    public static final String STATUS_CANCELLED = "CANCELLED";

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
    public InvitationResponseDTO createInvitation(
            String groupId, InvitationCreateRequestDTO request, String authenticatedUserId) {
        Group group = groupRepository.findByIdForUpdate(groupId)
                .orElseThrow(() -> new GroupNotFoundException(groupId));

        if (!isOwner(groupId, authenticatedUserId)) {
            throw new GroupOperationForbiddenException(
                    "Only a group owner may invite members");
        }
        if (GroupService.STATUS_ARCHIVED.equals(group.getStatus())) {
            throw new GroupArchivedException(groupId);
        }

        String inviteeUserId = request.inviteeUserId().trim();
        membershipRepository.findByGroupIdAndUserId(groupId, inviteeUserId)
                .ifPresent(existing -> {
                    throw new DuplicateInvitationException("User is already a member of this group");
                });
        invitationRepository.findByGroupIdAndInviteeUserIdAndStatus(groupId, inviteeUserId, STATUS_PENDING)
                .ifPresent(existing -> {
                    throw new DuplicateInvitationException(
                            "A pending invitation already exists for this user and group");
                });

        Instant now = Instant.now();
        Invitation invitation = new Invitation();
        invitation.setInvitationId(UUID.randomUUID().toString());
        invitation.setGroupId(groupId);
        invitation.setInviteeUserId(inviteeUserId);
        invitation.setInvitedByUserId(authenticatedUserId);
        invitation.setStatus(STATUS_PENDING);
        invitation.setCreatedAt(now);
        invitation.setUpdatedAt(now);
        return toResponse(invitationRepository.save(invitation));
    }

    @Transactional(readOnly = true)
    public InvitationResponseDTO getInvitationById(String invitationId, String authenticatedUserId) {
        Invitation invitation = requireInvitation(invitationId);
        boolean allowed = invitation.getInviteeUserId().equals(authenticatedUserId)
                || isOwner(invitation.getGroupId(), authenticatedUserId);
        if (!allowed) {
            throw new GroupOperationForbiddenException(
                    "Only the invited user or a group owner may view this invitation");
        }
        return toResponse(invitation);
    }

    @Transactional(readOnly = true)
    public List<InvitationResponseDTO> listInvitationsForUser(String authenticatedUserId, String statusFilter) {
        if (statusFilter != null && !statusFilter.isBlank()) {
            String normalized = statusFilter.trim().toUpperCase();
            return invitationRepository
                    .findByInviteeUserIdAndStatusOrderByCreatedAtDesc(authenticatedUserId, normalized)
                    .stream()
                    .map(this::toResponse)
                    .toList();
        }
        return invitationRepository.findByInviteeUserIdOrderByCreatedAtDesc(authenticatedUserId)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    public InvitationResponseDTO acceptInvitation(String invitationId, String authenticatedUserId) {
        LockedContext ctx = lockGroupThenInvitation(invitationId);
        Invitation invitation = ctx.invitation();
        Group group = ctx.group();

        requireInviteeAndPending(invitation, authenticatedUserId);
        if (GroupService.STATUS_ARCHIVED.equals(group.getStatus())) {
            throw new GroupArchivedException(group.getGroupId());
        }

        if (membershipRepository.existsByGroupIdAndUserId(invitation.getGroupId(), authenticatedUserId)) {
            throw new DuplicateInvitationException("User is already a member of this group");
        }

        Instant now = Instant.now();
        GroupMembership membership = new GroupMembership();
        membership.setMembershipId(UUID.randomUUID().toString());
        membership.setGroupId(invitation.getGroupId());
        membership.setUserId(authenticatedUserId);
        membership.setRole(GroupService.ROLE_MEMBER);
        membership.setCreatedAt(now);
        membershipRepository.save(membership);

        invitation.setStatus(STATUS_ACCEPTED);
        invitation.setUpdatedAt(now);
        return toResponse(invitationRepository.save(invitation));
    }

    @Transactional
    public InvitationResponseDTO rejectInvitation(String invitationId, String authenticatedUserId) {
        LockedContext ctx = lockGroupThenInvitation(invitationId);
        Invitation invitation = ctx.invitation();
        requireInviteeAndPending(invitation, authenticatedUserId);

        invitation.setStatus(STATUS_DECLINED);
        invitation.setUpdatedAt(Instant.now());
        return toResponse(invitationRepository.save(invitation));
    }

    @Transactional
    public InvitationResponseDTO cancelInvitation(String invitationId, String authenticatedUserId) {
        LockedContext ctx = lockGroupThenInvitation(invitationId);
        Invitation invitation = ctx.invitation();
        if (!isOwner(invitation.getGroupId(), authenticatedUserId)) {
            throw new GroupOperationForbiddenException(
                    "Only a group owner may cancel invitations");
        }
        if (!STATUS_PENDING.equals(invitation.getStatus())) {
            throw new InvalidInvitationStateException("Only pending invitations can be cancelled");
        }

        invitation.setStatus(STATUS_CANCELLED);
        invitation.setUpdatedAt(Instant.now());
        return toResponse(invitationRepository.save(invitation));
    }

    /**
     * Consistent lock ordering: Group row first, Invitation row second (matches archiveGroup).
     * Uses a scalar query for groupId so the Invitation entity is NOT cached in Hibernate's
     * L1 persistence context before the lock is acquired, guaranteeing fresh DB state.
     */
    private LockedContext lockGroupThenInvitation(String invitationId) {
        String groupId = invitationRepository.findGroupIdById(invitationId)
                .orElseThrow(() -> new InvitationNotFoundException(invitationId));

        Group group = groupRepository.findByIdForUpdate(groupId)
                .orElseThrow(() -> new GroupNotFoundException(groupId));
        Invitation lockedInvitation = invitationRepository.findByIdForUpdate(invitationId)
                .orElseThrow(() -> new InvitationNotFoundException(invitationId));

        if (!groupId.equals(lockedInvitation.getGroupId())) {
            throw new InvalidInvitationStateException("Invitation group association changed concurrently");
        }
        return new LockedContext(group, lockedInvitation);
    }

    private record LockedContext(Group group, Invitation invitation) {
    }

    private void requireInviteeAndPending(Invitation invitation, String authenticatedUserId) {
        if (!invitation.getInviteeUserId().equals(authenticatedUserId)) {
            throw new GroupOperationForbiddenException(
                    "Only the invited user can respond to this invitation");
        }
        if (!STATUS_PENDING.equals(invitation.getStatus())) {
            throw new InvalidInvitationStateException("Invitation has already been answered or cancelled");
        }
    }

    private boolean isOwner(String groupId, String userId) {
        return membershipRepository.findByGroupIdAndUserId(groupId, userId)
                .map(m -> GroupService.ROLE_OWNER.equals(m.getRole()))
                .orElse(false);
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
                invitation.getCreatedAt(),
                invitation.getUpdatedAt());
    }
}
