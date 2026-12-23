package com.circleup.call.controller;

import com.circleup.call.dto.CallJoinResponse;
import com.circleup.call.dto.CallParticipantResponse;
import com.circleup.call.dto.CallSessionResponse;
import com.circleup.call.dto.StartCallRequest;
import com.circleup.call.service.CallService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/calls")
public class CallController {

	private final CallService callService;

	public CallController(CallService callService) {
		this.callService = callService;
	}

	@PostMapping
	public ResponseEntity<CallJoinResponse> startCall(
			@Valid @RequestBody StartCallRequest request,
			Authentication authentication
	) {
		UUID actorId = UUID.fromString(authentication.getName());
		return ResponseEntity.status(HttpStatus.CREATED).body(callService.startCall(actorId, request));
	}

	@PostMapping("/{callId}/join")
	public ResponseEntity<CallJoinResponse> joinCall(
			@PathVariable UUID callId,
			Authentication authentication
	) {
		UUID actorId = UUID.fromString(authentication.getName());
		return ResponseEntity.ok(callService.joinCall(actorId, callId));
	}

	@PostMapping("/{callId}/leave")
	public ResponseEntity<CallParticipantResponse> leaveCall(
			@PathVariable UUID callId,
			Authentication authentication
	) {
		UUID actorId = UUID.fromString(authentication.getName());
		return ResponseEntity.ok(callService.leaveCall(actorId, callId));
	}

	@PostMapping("/{callId}/end")
	public ResponseEntity<CallSessionResponse> endCall(
			@PathVariable UUID callId,
			Authentication authentication
	) {
		UUID actorId = UUID.fromString(authentication.getName());
		return ResponseEntity.ok(callService.endCall(actorId, callId));
	}

	@GetMapping("/{callId}")
	public ResponseEntity<CallSessionResponse> getCall(
			@PathVariable UUID callId,
			Authentication authentication
	) {
		UUID actorId = UUID.fromString(authentication.getName());
		return ResponseEntity.ok(callService.getCall(actorId, callId));
	}

	@GetMapping("/groups/{groupId}")
	public ResponseEntity<List<CallSessionResponse>> listGroupCalls(
			@PathVariable UUID groupId,
			Authentication authentication
	) {
		UUID actorId = UUID.fromString(authentication.getName());
		return ResponseEntity.ok(callService.listGroupCalls(actorId, groupId));
	}
}
