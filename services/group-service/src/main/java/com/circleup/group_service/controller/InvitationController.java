package com.circleup.group_service.controller;

import java.util.List;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.circleup.group_service.dto.InvitationActionRequestDTO;
import com.circleup.group_service.dto.InvitationCreateRequestDTO;
import com.circleup.group_service.dto.InvitationResponseDTO;
import com.circleup.group_service.security.AuthenticatedUserSupport;
import com.circleup.group_service.service.InvitationService;

/**
 * Authenticated HTTP boundary for invitation operations.
 * Caller identity is always derived from the validated JWT subject.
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
            @Valid @RequestBody InvitationCreateRequestDTO request,
            Authentication authentication) {
        String callerId = AuthenticatedUserSupport.requireUserIdString(authentication);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(invitationService.createInvitation(groupId, request, callerId));
    }

    @GetMapping("/api/invitations")
    public List<InvitationResponseDTO> listMyInvitations(
            @RequestParam(name = "status", required = false) String status,
            Authentication authentication) {
        String callerId = AuthenticatedUserSupport.requireUserIdString(authentication);
        return invitationService.listInvitationsForUser(callerId, status);
    }

    @GetMapping("/api/invitations/{invitationId}")
    public InvitationResponseDTO getInvitationById(
            @PathVariable String invitationId,
            Authentication authentication) {
        String callerId = AuthenticatedUserSupport.requireUserIdString(authentication);
        return invitationService.getInvitationById(invitationId, callerId);
    }

    @PostMapping("/api/invitations/{invitationId}/accept")
    public InvitationResponseDTO acceptInvitation(
            @PathVariable String invitationId,
            @RequestBody(required = false) InvitationActionRequestDTO request,
            Authentication authentication) {
        String callerId = AuthenticatedUserSupport.requireUserIdString(authentication);
        return invitationService.acceptInvitation(invitationId, callerId);
    }

    @PostMapping("/api/invitations/{invitationId}/reject")
    public InvitationResponseDTO rejectInvitation(
            @PathVariable String invitationId,
            @RequestBody(required = false) InvitationActionRequestDTO request,
            Authentication authentication) {
        String callerId = AuthenticatedUserSupport.requireUserIdString(authentication);
        return invitationService.rejectInvitation(invitationId, callerId);
    }

    @PostMapping("/api/invitations/{invitationId}/cancel")
    public InvitationResponseDTO cancelInvitation(
            @PathVariable String invitationId,
            Authentication authentication) {
        String callerId = AuthenticatedUserSupport.requireUserIdString(authentication);
        return invitationService.cancelInvitation(invitationId, callerId);
    }
}
