package com.circleup.group_service.service;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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

/**
 * Business layer for group lifecycle, membership, and role management.
 * All caller identities must come from the validated JWT subject.
 */
@Service
public class GroupService {

    public static final String ROLE_OWNER = "OWNER";
    public static final String ROLE_MEMBER = "MEMBER";
    public static final String STATUS_ACTIVE = "ACTIVE";
    public static final String STATUS_ARCHIVED = "ARCHIVED";

    private final GroupRepository groupRepository;
    private final GroupMembershipRepository membershipRepository;
    private final InvitationRepository invitationRepository;

    public GroupService(GroupRepository groupRepository,
            GroupMembershipRepository membershipRepository,
            InvitationRepository invitationRepository) {
        this.groupRepository = groupRepository;
        this.membershipRepository = membershipRepository;
        this.invitationRepository = invitationRepository;
    }

    @Transactional
    public GroupResponseDTO createGroup(GroupCreateRequestDTO request, String authenticatedUserId) {
        Instant now = Instant.now();

        Group group = new Group();
        group.setGroupId(UUID.randomUUID().toString());
        group.setName(request.name().trim());
        group.setDescription(request.description() != null ? request.description().trim() : null);
        group.setCreatedByUserId(authenticatedUserId);
        group.setStatus(STATUS_ACTIVE);
        group.setCreatedAt(now);
        group.setUpdatedAt(now);
        group = groupRepository.save(group);

        GroupMembership ownerMembership = new GroupMembership();
        ownerMembership.setMembershipId(UUID.randomUUID().toString());
        ownerMembership.setGroupId(group.getGroupId());
        ownerMembership.setUserId(authenticatedUserId);
        ownerMembership.setRole(ROLE_OWNER);
        ownerMembership.setCreatedAt(now);
        membershipRepository.save(ownerMembership);

        return toResponse(group, List.of(ownerMembership));
    }

    @Transactional(readOnly = true)
    public GroupResponseDTO getGroupById(String groupId, String authenticatedUserId) {
        Group group = requireGroup(groupId);
        requireMember(groupId, authenticatedUserId);
        return toResponse(group, membershipRepository.findByGroupId(groupId));
    }

    @Transactional(readOnly = true)
    public List<GroupSummaryDTO> listGroupsForMember(String authenticatedUserId, boolean includeArchived) {
        List<String> groupIds = membershipRepository.findByUserId(authenticatedUserId).stream()
                .map(GroupMembership::getGroupId)
                .toList();
        return groupRepository.findAllById(groupIds).stream()
                .filter(g -> includeArchived || STATUS_ACTIVE.equals(g.getStatus()))
                .map(this::toSummary)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<GroupMemberDTO> listMembers(String groupId, String authenticatedUserId) {
        requireGroup(groupId);
        requireMember(groupId, authenticatedUserId);
        return membershipRepository.findByGroupId(groupId).stream()
                .map(this::toMemberDto)
                .toList();
    }

    @Transactional
    public GroupResponseDTO updateGroup(String groupId, GroupUpdateRequestDTO request, String authenticatedUserId) {
        Group group = requireGroupForUpdate(groupId);
        requireOwner(groupId, authenticatedUserId);
        requireActive(group);

        if (request.name() != null) {
            String trimmedName = request.name().trim();
            if (trimmedName.isEmpty()) {
                throw new IllegalArgumentException("name must not be blank");
            }
            group.setName(trimmedName);
        }
        if (request.description() != null) {
            group.setDescription(request.description().trim());
        }
        group.setUpdatedAt(Instant.now());
        group = groupRepository.save(group);
        return toResponse(group, membershipRepository.findByGroupId(groupId));
    }

    @Transactional
    public GroupResponseDTO archiveGroup(String groupId, String authenticatedUserId) {
        Group group = requireGroupForUpdate(groupId);
        requireOwner(groupId, authenticatedUserId);

        if (STATUS_ARCHIVED.equals(group.getStatus())) {
            throw new GroupArchivedException(groupId);
        }

        Instant now = Instant.now();
        group.setStatus(STATUS_ARCHIVED);
        group.setArchivedAt(now);
        group.setUpdatedAt(now);
        group = groupRepository.save(group);

        List<Invitation> pendingInvites = invitationRepository.findByGroupIdAndStatus(
                groupId, InvitationService.STATUS_PENDING);
        for (Invitation inv : pendingInvites) {
            inv.setStatus(InvitationService.STATUS_CANCELLED);
            inv.setUpdatedAt(now);
        }
        if (!pendingInvites.isEmpty()) {
            invitationRepository.saveAll(pendingInvites);
        }

        return toResponse(group, membershipRepository.findByGroupId(groupId));
    }

    @Transactional
    public GroupMemberDTO updateMemberRole(
            String groupId, String targetUserId, String requestedRole, String authenticatedUserId) {
        Group group = requireGroupForUpdate(groupId);
        requireOwner(groupId, authenticatedUserId);
        requireActive(group);

        String normalizedRole = requestedRole == null ? "" : requestedRole.trim().toUpperCase();
        if (!ROLE_OWNER.equals(normalizedRole) && !ROLE_MEMBER.equals(normalizedRole)) {
            throw new InvalidMemberRoleException(requestedRole);
        }

        GroupMembership membership = membershipRepository.findByGroupIdAndUserId(groupId, targetUserId)
                .orElseThrow(() -> new MemberNotFoundException(groupId, targetUserId));

        if (ROLE_OWNER.equals(membership.getRole()) && ROLE_MEMBER.equals(normalizedRole)) {
            long ownerCount = membershipRepository.countByGroupIdAndRole(groupId, ROLE_OWNER);
            if (ownerCount <= 1) {
                throw new LastOwnerException(
                        "Cannot demote the last OWNER of group " + groupId + ". Promote another member first.");
            }
        }

        membership.setRole(normalizedRole);
        membership = membershipRepository.save(membership);
        return toMemberDto(membership);
    }

    @Transactional
    public void removeMember(String groupId, String targetUserId, String authenticatedUserId) {
        Group group = requireGroupForUpdate(groupId);
        requireOwner(groupId, authenticatedUserId);
        requireActive(group);

        GroupMembership membership = membershipRepository.findByGroupIdAndUserId(groupId, targetUserId)
                .orElseThrow(() -> new MemberNotFoundException(groupId, targetUserId));

        if (ROLE_OWNER.equals(membership.getRole())) {
            long ownerCount = membershipRepository.countByGroupIdAndRole(groupId, ROLE_OWNER);
            if (ownerCount <= 1) {
                throw new LastOwnerException(
                        "Cannot remove the last OWNER of group " + groupId + ". Promote another member first.");
            }
        }

        membershipRepository.delete(membership);
    }

    @Transactional
    public void leaveGroup(String groupId, String authenticatedUserId) {
        Group group = requireGroupForUpdate(groupId);
        requireActive(group);

        GroupMembership membership = membershipRepository.findByGroupIdAndUserId(groupId, authenticatedUserId)
                .orElseThrow(() -> new GroupOperationForbiddenException(
                        "You are not a member of group " + groupId));

        if (ROLE_OWNER.equals(membership.getRole())) {
            long ownerCount = membershipRepository.countByGroupIdAndRole(groupId, ROLE_OWNER);
            if (ownerCount <= 1) {
                throw new LastOwnerException(
                        "Cannot leave group " + groupId + " as the last OWNER. Promote another member or archive the group.");
            }
        }

        membershipRepository.delete(membership);
    }

    private Group requireGroup(String groupId) {
        return groupRepository.findById(groupId)
                .orElseThrow(() -> new GroupNotFoundException(groupId));
    }

    private Group requireGroupForUpdate(String groupId) {
        return groupRepository.findByIdForUpdate(groupId)
                .orElseThrow(() -> new GroupNotFoundException(groupId));
    }

    private void requireActive(Group group) {
        if (STATUS_ARCHIVED.equals(group.getStatus())) {
            throw new GroupArchivedException(group.getGroupId());
        }
    }

    private void requireMember(String groupId, String userId) {
        if (!membershipRepository.existsByGroupIdAndUserId(groupId, userId)) {
            throw new GroupOperationForbiddenException(
                    "You must be a member of this group to view it");
        }
    }

    private void requireOwner(String groupId, String userId) {
        boolean isOwner = membershipRepository.findByGroupIdAndUserId(groupId, userId)
                .map(m -> ROLE_OWNER.equals(m.getRole()))
                .orElse(false);
        if (!isOwner) {
            throw new GroupOperationForbiddenException(
                    "Only a group owner may perform this operation");
        }
    }

    private GroupResponseDTO toResponse(Group group, List<GroupMembership> memberships) {
        List<GroupMemberDTO> members = memberships.stream()
                .map(this::toMemberDto)
                .toList();
        return new GroupResponseDTO(
                group.getGroupId(),
                group.getName(),
                group.getDescription(),
                group.getCreatedByUserId(),
                group.getCreatedAt(),
                members,
                group.getStatus(),
                group.getArchivedAt(),
                group.getUpdatedAt());
    }

    private GroupMemberDTO toMemberDto(GroupMembership membership) {
        return new GroupMemberDTO(
                membership.getUserId(),
                membership.getRole(),
                membership.getCreatedAt());
    }

    private GroupSummaryDTO toSummary(Group group) {
        return new GroupSummaryDTO(
                group.getGroupId(),
                group.getName(),
                group.getDescription(),
                group.getCreatedByUserId(),
                group.getCreatedAt(),
                group.getStatus(),
                group.getArchivedAt(),
                group.getUpdatedAt());
    }
}
