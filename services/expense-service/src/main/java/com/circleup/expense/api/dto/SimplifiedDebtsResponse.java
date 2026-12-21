package com.circleup.expense.api.dto;

import com.circleup.expense.domain.MoneyPolicy;
import com.circleup.expense.service.BalanceService;
import com.circleup.expense.service.DebtSimplifier;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Simplified settlement plan minimizing transactions required to clear all group balances.
 */
public record SimplifiedDebtsResponse(
		UUID groupId,
		int transactionCount,
		BigDecimal totalDebtAmount,
		List<DebtTransferResponse> debts) {

	public static SimplifiedDebtsResponse from(BalanceService.GroupBalanceSnapshot snapshot) {
		List<DebtTransferResponse> transfers = snapshot.simplifiedDebts().stream()
				.map(DebtTransferResponse::from)
				.toList();
		BigDecimal totalDebt = MoneyPolicy.sum(
				snapshot.simplifiedDebts().stream().map(DebtSimplifier.SimplifiedDebt::amount).toList()
		);
		return new SimplifiedDebtsResponse(
				snapshot.groupId(),
				transfers.size(),
				totalDebt,
				transfers
		);
	}
}
