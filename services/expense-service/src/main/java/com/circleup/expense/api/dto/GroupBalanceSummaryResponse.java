package com.circleup.expense.api.dto;

import com.circleup.expense.service.BalanceService;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Complete group balance summary including per-participant net balances and who owes whom.
 */
public record GroupBalanceSummaryResponse(
		UUID groupId,
		BigDecimal totalExpenseAmount,
		BigDecimal totalSettledAmount,
		BigDecimal netBalanceSum,
		List<ParticipantBalanceResponse> balances,
		List<DebtTransferResponse> whoOwesWhom) {

	public static GroupBalanceSummaryResponse from(BalanceService.GroupBalanceSnapshot snapshot) {
		return new GroupBalanceSummaryResponse(
				snapshot.groupId(),
				snapshot.totalExpenseAmount(),
				snapshot.totalSettledAmount(),
				snapshot.netBalanceSum(),
				snapshot.balances().stream().map(ParticipantBalanceResponse::from).toList(),
				snapshot.simplifiedDebts().stream().map(DebtTransferResponse::from).toList()
		);
	}
}
