package com.circleup.expense.api;

import com.circleup.expense.api.dto.GroupBalanceSummaryResponse;
import com.circleup.expense.api.dto.ParticipantBalanceDetailResponse;
import com.circleup.expense.api.dto.SimplifiedDebtsResponse;
import com.circleup.expense.service.BalanceService;
import com.circleup.expense.service.ExpenseAccessPolicy;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * REST endpoints for group expense balances, who owes whom, and simplified debts.
 */
@RestController
@RequestMapping("/api/expenses")
public class BalanceController {

	private final BalanceService balanceService;
	private final ExpenseAccessPolicy accessPolicy;

	public BalanceController(BalanceService balanceService, ExpenseAccessPolicy accessPolicy) {
		this.balanceService = balanceService;
		this.accessPolicy = accessPolicy;
	}

	@GetMapping("/group/{groupId}/balances")
	public ResponseEntity<GroupBalanceSummaryResponse> getGroupBalances(
			@PathVariable UUID groupId,
			@RequestHeader(value = "X-User-Id", required = false) String actorHeader) {
		UUID actorId = accessPolicy.resolveOptionalActorUserId(actorHeader);
		accessPolicy.assertCanAccessGroup(actorId, groupId);
		return ResponseEntity.ok(GroupBalanceSummaryResponse.from(balanceService.getGroupBalances(groupId)));
	}

	@GetMapping("/group/{groupId}/balances/{userId}")
	public ResponseEntity<ParticipantBalanceDetailResponse> getParticipantBalance(
			@PathVariable UUID groupId,
			@PathVariable UUID userId,
			@RequestHeader(value = "X-User-Id", required = false) String actorHeader) {
		UUID actorId = accessPolicy.resolveOptionalActorUserId(actorHeader);
		accessPolicy.assertCanAccessGroup(actorId, groupId);
		return ResponseEntity.ok(
				ParticipantBalanceDetailResponse.from(balanceService.getParticipantBalance(groupId, userId))
		);
	}

	@GetMapping("/group/{groupId}/simplified-debts")
	public ResponseEntity<SimplifiedDebtsResponse> getSimplifiedDebts(
			@PathVariable UUID groupId,
			@RequestHeader(value = "X-User-Id", required = false) String actorHeader) {
		UUID actorId = accessPolicy.resolveOptionalActorUserId(actorHeader);
		accessPolicy.assertCanAccessGroup(actorId, groupId);
		return ResponseEntity.ok(SimplifiedDebtsResponse.from(balanceService.getGroupBalances(groupId)));
	}
}
