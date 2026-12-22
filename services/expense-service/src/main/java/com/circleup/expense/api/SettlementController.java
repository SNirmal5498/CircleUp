package com.circleup.expense.api;

import com.circleup.expense.api.dto.CreateSettlementRequest;
import com.circleup.expense.api.dto.SettlementResponse;
import com.circleup.expense.domain.Settlement;
import com.circleup.expense.security.AuthenticatedUserSupport;
import com.circleup.expense.service.ExpenseAccessPolicy;
import com.circleup.expense.service.SettlementService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.List;
import java.util.UUID;

/**
 * REST endpoints for recording and inspecting group settlement payments.
 */
@RestController
@RequestMapping("/api/expenses")
public class SettlementController {

	private final SettlementService settlementService;
	private final ExpenseAccessPolicy accessPolicy;

	public SettlementController(SettlementService settlementService, ExpenseAccessPolicy accessPolicy) {
		this.settlementService = settlementService;
		this.accessPolicy = accessPolicy;
	}

	@PostMapping("/settlements")
	public ResponseEntity<SettlementResponse> recordSettlement(
			@Valid @RequestBody CreateSettlementRequest request,
			Authentication authentication) {
		UUID actorId = AuthenticatedUserSupport.requireUserId(authentication);
		Settlement saved = settlementService.recordSettlement(request.toCommand(actorId));
		URI location = ServletUriComponentsBuilder.fromCurrentRequest()
				.path("/{id}")
				.buildAndExpand(saved.getId())
				.toUri();
		return ResponseEntity.created(location).body(SettlementResponse.from(saved));
	}

	@GetMapping("/settlements/{settlementId}")
	public ResponseEntity<SettlementResponse> getSettlement(
			@PathVariable UUID settlementId,
			Authentication authentication) {
		UUID actorId = AuthenticatedUserSupport.requireUserId(authentication);
		Settlement settlement = settlementService.getSettlement(settlementId);
		accessPolicy.assertCanAccessGroup(actorId, settlement.getGroupId());
		return ResponseEntity.ok(SettlementResponse.from(settlement));
	}

	@GetMapping("/group/{groupId}/settlements")
	public ResponseEntity<List<SettlementResponse>> getGroupSettlements(
			@PathVariable UUID groupId,
			Authentication authentication) {
		UUID actorId = AuthenticatedUserSupport.requireUserId(authentication);
		accessPolicy.assertCanAccessGroup(actorId, groupId);
		List<SettlementResponse> history = settlementService.getSettlementsForGroup(groupId).stream()
				.map(SettlementResponse::from)
				.toList();
		return ResponseEntity.ok(history);
	}

	@GetMapping("/group/{groupId}/settlements/user/{userId}")
	public ResponseEntity<List<SettlementResponse>> getParticipantSettlements(
			@PathVariable UUID groupId,
			@PathVariable UUID userId,
			Authentication authentication) {
		UUID actorId = AuthenticatedUserSupport.requireUserId(authentication);
		accessPolicy.assertCanAccessGroup(actorId, groupId);
		List<SettlementResponse> history = settlementService
				.getSettlementsForGroupParticipant(groupId, userId)
				.stream()
				.map(SettlementResponse::from)
				.toList();
		return ResponseEntity.ok(history);
	}
}
