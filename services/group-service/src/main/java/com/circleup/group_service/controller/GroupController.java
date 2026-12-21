package com.circleup.group_service.controller;

import java.util.List;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.circleup.group_service.dto.GroupCreateRequestDTO;
import com.circleup.group_service.dto.GroupMemberDTO;
import com.circleup.group_service.dto.GroupResponseDTO;
import com.circleup.group_service.dto.GroupSummaryDTO;
import com.circleup.group_service.dto.GroupUpdateRequestDTO;
import com.circleup.group_service.dto.MemberRoleUpdateRequestDTO;
import com.circleup.group_service.security.AuthenticatedUserSupport;
import com.circleup.group_service.service.GroupService;

/**
 * Authenticated HTTP boundary for group, membership, and role operations.
 * Caller identity is always derived from the validated JWT subject.
 */
@RestController
@RequestMapping("/api/groups")
public class GroupController {

    private final GroupService groupService;

    public GroupController(GroupService groupService) {
        this.groupService = groupService;
    }

    @PostMapping
    public ResponseEntity<GroupResponseDTO> createGroup(
            @Valid @RequestBody GroupCreateRequestDTO request,
            Authentication authentication) {
        String callerId = AuthenticatedUserSupport.requireUserIdString(authentication);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(groupService.createGroup(request, callerId));
    }

    @GetMapping
    public List<GroupSummaryDTO> listMyGroups(
            @RequestParam(name = "includeArchived", defaultValue = "false") boolean includeArchived,
            Authentication authentication) {
        String callerId = AuthenticatedUserSupport.requireUserIdString(authentication);
        return groupService.listGroupsForMember(callerId, includeArchived);
    }

    @GetMapping("/{groupId}")
    public GroupResponseDTO getGroupById(
            @PathVariable String groupId,
            Authentication authentication) {
        String callerId = AuthenticatedUserSupport.requireUserIdString(authentication);
        return groupService.getGroupById(groupId, callerId);
    }

    @PutMapping("/{groupId}")
    public GroupResponseDTO updateGroup(
            @PathVariable String groupId,
            @Valid @RequestBody GroupUpdateRequestDTO request,
            Authentication authentication) {
        String callerId = AuthenticatedUserSupport.requireUserIdString(authentication);
        return groupService.updateGroup(groupId, request, callerId);
    }

    @PostMapping("/{groupId}/archive")
    public GroupResponseDTO archiveGroup(
            @PathVariable String groupId,
            Authentication authentication) {
        String callerId = AuthenticatedUserSupport.requireUserIdString(authentication);
        return groupService.archiveGroup(groupId, callerId);
    }

    @GetMapping("/{groupId}/members")
    public List<GroupMemberDTO> listMembers(
            @PathVariable String groupId,
            Authentication authentication) {
        String callerId = AuthenticatedUserSupport.requireUserIdString(authentication);
        return groupService.listMembers(groupId, callerId);
    }

    @PatchMapping("/{groupId}/members/{userId}/role")
    public GroupMemberDTO updateMemberRole(
            @PathVariable String groupId,
            @PathVariable String userId,
            @Valid @RequestBody MemberRoleUpdateRequestDTO request,
            Authentication authentication) {
        String callerId = AuthenticatedUserSupport.requireUserIdString(authentication);
        return groupService.updateMemberRole(groupId, userId, request.role(), callerId);
    }

    @DeleteMapping("/{groupId}/members/{userId}")
    public ResponseEntity<Void> removeMember(
            @PathVariable String groupId,
            @PathVariable String userId,
            Authentication authentication) {
        String callerId = AuthenticatedUserSupport.requireUserIdString(authentication);
        groupService.removeMember(groupId, userId, callerId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{groupId}/leave")
    public ResponseEntity<Void> leaveGroup(
            @PathVariable String groupId,
            Authentication authentication) {
        String callerId = AuthenticatedUserSupport.requireUserIdString(authentication);
        groupService.leaveGroup(groupId, callerId);
        return ResponseEntity.noContent().build();
    }
}
