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
import com.circleup.group_service.exception.GroupNotFoundException;
import com.circleup.group_service.exception.GroupOperationForbiddenException;
import com.circleup.group_service.repository.GroupMembershipRepository;
import com.circleup.group_service.repository.GroupRepository;

/**
 * Business layer for groups and their memberships.
 *
 * Rules implemented here:
 * - creating a group also creates the OWNER membership for the creator;
 * - group updates are restricted to the group's OWNER role membership;
 * - listing returns the groups of which a given user is a member.
 */
@Service
public class GroupService {

    /** Stored role strings; kept as constants so entity, service and tests agree. */
    public static final String ROLE_OWNER = "OWNER";
    public static final String ROLE_MEMBER = "MEMBER";

    private final GroupRepository groupRepository;
    private final GroupMembershipRepository membershipRepository;

    public GroupService(GroupRepository groupRepository,
            GroupMembershipRepository membershipRepository) {
        this.groupRepository = groupRepository;
        this.membershipRepository = membershipRepository;
    }

    @Transactional
    public GroupResponseDTO createGroup(GroupCreateRequestDTO request) {
        Group group = new Group();
        group.setGroupId(UUID.randomUUID().toString());
        group.setName(request.name());
        group.setDescription(request.description());
        group.setCreatedByUserId(request.createdByUserId());
        group.setCreatedAt(Instant.now());
        group = groupRepository.save(group);

        GroupMembership ownerMembership = new GroupMembership();
        ownerMembership.setMembershipId(UUID.randomUUID().toString());
        ownerMembership.setGroupId(group.getGroupId());
        ownerMembership.setUserId(request.createdByUserId());
        ownerMembership.setRole(ROLE_OWNER);
        ownerMembership.setCreatedAt(Instant.now());
        membershipRepository.save(ownerMembership);

        return toResponse(group, List.of(ownerMembership));
    }

    @Transactional(readOnly = true)
    public GroupResponseDTO getGroupById(String groupId) {
        Group group = requireGroup(groupId);
        return toResponse(group, membershipRepository.findByGroupId(groupId));
    }

    @Transactional(readOnly = true)
    public List<GroupSummaryDTO> listGroupsForMember(String memberUserId) {
        List<String> groupIds = membershipRepository.findByUserId(memberUserId).stream()
                .map(GroupMembership::getGroupId)
                .toList();
        return groupRepository.findAllById(groupIds).stream()
                .map(this::toSummary)
                .toList();
    }

    @Transactional
    public GroupResponseDTO updateGroup(String groupId, GroupUpdateRequestDTO request) {
        Group group = requireGroup(groupId);

        boolean actingUserIsOwner = membershipRepository
                .findByGroupIdAndUserId(groupId, request.requestingUserId())
                .map(membership -> ROLE_OWNER.equals(membership.getRole()))
                .orElse(false);
        if (!actingUserIsOwner) {
            throw new GroupOperationForbiddenException(
                    "Only the group owner may update the group");
        }

        if (request.name() != null) {
            group.setName(request.name());
        }
        if (request.description() != null) {
            group.setDescription(request.description());
        }
        group = groupRepository.save(group);
        return toResponse(group, membershipRepository.findByGroupId(groupId));
    }

    private Group requireGroup(String groupId) {
        return groupRepository.findById(groupId)
                .orElseThrow(() -> new GroupNotFoundException(groupId));
    }

    private GroupResponseDTO toResponse(Group group, List<GroupMembership> memberships) {
        List<GroupMemberDTO> members = memberships.stream()
                .map(membership -> new GroupMemberDTO(
                        membership.getUserId(),
                        membership.getRole(),
                        membership.getCreatedAt()))
                .toList();
        return new GroupResponseDTO(
                group.getGroupId(),
                group.getName(),
                group.getDescription(),
                group.getCreatedByUserId(),
                group.getCreatedAt(),
                members);
    }

    private GroupSummaryDTO toSummary(Group group) {
        return new GroupSummaryDTO(
                group.getGroupId(),
                group.getName(),
                group.getDescription(),
                group.getCreatedByUserId(),
                group.getCreatedAt());
    }
}
