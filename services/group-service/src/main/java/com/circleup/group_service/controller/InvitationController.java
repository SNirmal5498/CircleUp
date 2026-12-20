package com.circleup.group_service.controller;

import java.util.List;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.circleup.group_service.dto.InvitationActionRequestDTO;
import com.circleup.group_service.dto.InvitationCreateRequestDTO;
import com.circleup.group_service.dto.InvitationResponseDTO;
import com.circleup.group_service.service.InvitationService;

/**
 * HTTP boundary for invitation operations.
 *
 *   POST /api/groups/{groupId}/invitations          create invitation (owner only) (201)
 *   GET  /api/invitations/{invitationId}            read invitation (200)
 *   POST /api/invitations/{invitationId}/accept     accept (invitee only) (200)
 *   POST /api/invitations/{invitationId}/reject     reject (invitee only) (200)
 */
@RestController
public class InvitationController {

    private final InvitationService invitationService;

    public InvitationController(InvitationService invitationService) {
        this.invitationService = invitationService;
    }

    @PostMapping("/api/groups/{groupId}/invitations")
    public ResponseEntity<InvitationResponseDTO> createInvitation(
            @PathVariable String groupId,
            @Valid @RequestBody InvitationCreateRequestDTO request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(invitationService.createInvitation(groupId, request));
    }

    @GetMapping("/api/invitations")
    public List<InvitationResponseDTO> listInvitationsForUser(
            @RequestParam(name = "inviteeUserId") String inviteeUserId) {
        return invitationService.listInvitationsForUser(inviteeUserId);
    }

    @GetMapping("/api/invitations/{invitationId}")
    public InvitationResponseDTO getInvitationById(@PathVariable String invitationId) {
        return invitationService.getInvitationById(invitationId);
    }

    @PostMapping("/api/invitations/{invitationId}/accept")
    public InvitationResponseDTO acceptInvitation(@PathVariable String invitationId,
            @Valid @RequestBody InvitationActionRequestDTO request) {
        return invitationService.acceptInvitation(invitationId, request);
    }

    @PostMapping("/api/invitations/{invitationId}/reject")
    public InvitationResponseDTO rejectInvitation(@PathVariable String invitationId,
            @Valid @RequestBody InvitationActionRequestDTO request) {
        return invitationService.rejectInvitation(invitationId, request);
    }
}
