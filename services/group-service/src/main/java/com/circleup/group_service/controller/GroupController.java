package com.circleup.group_service.controller;

import java.util.List;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.circleup.group_service.dto.GroupCreateRequestDTO;
import com.circleup.group_service.dto.GroupResponseDTO;
import com.circleup.group_service.dto.GroupSummaryDTO;
import com.circleup.group_service.dto.GroupUpdateRequestDTO;
import com.circleup.group_service.service.GroupService;

/**
 * HTTP boundary for group operations.
 *
 *   POST /api/groups                       create a group (201)
 *   GET  /api/groups/{groupId}             read one group with members (200)
 *   GET  /api/groups?memberUserId={id}     list that member's groups (200)
 *   PUT  /api/groups/{groupId}            update (owner only) (200)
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
            @Valid @RequestBody GroupCreateRequestDTO request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(groupService.createGroup(request));
    }

    @GetMapping("/{groupId}")
    public GroupResponseDTO getGroupById(@PathVariable String groupId) {
        return groupService.getGroupById(groupId);
    }

    @GetMapping
    public List<GroupSummaryDTO> listGroupsForMember(
            @RequestParam(name = "memberUserId") String memberUserId) {
        return groupService.listGroupsForMember(memberUserId);
    }

    @PutMapping("/{groupId}")
    public GroupResponseDTO updateGroup(@PathVariable String groupId,
            @Valid @RequestBody GroupUpdateRequestDTO request) {
        return groupService.updateGroup(groupId, request);
    }
}
