package com.circleup.expense.api.dto;

import com.circleup.expense.domain.BalanceStatus;
import com.circleup.expense.service.BalanceService;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Individual participant balance details within a group, including directional debts.
 */
public record ParticipantBalanceDetailResponse(
		UUID groupId,
		UUID userId,
		BigDecimal totalPaid,
		BigDecimal totalShare,
		BigDecimal totalSettlementsPaid,
		BigDecimal totalSettlementsReceived,
		BigDecimal netBalance,
		BalanceStatus status,
		List<DebtTransferResponse> owes,
		List<DebtTransferResponse> owedBy) {

	public static ParticipantBalanceDetailResponse from(BalanceService.ParticipantBalanceDetail detail) {
		BalanceService.ParticipantBalance b = detail.balance();
		return new ParticipantBalanceDetailResponse(
				detail.groupId(),
				b.userId(),
				b.totalPaid(),
				b.totalShare(),
				b.totalSettlementsPaid(),
				b.totalSettlementsReceived(),
				b.netBalance(),
				b.status(),
				detail.owes().stream().map(DebtTransferResponse::from).toList(),
				detail.owedBy().stream().map(DebtTransferResponse::from).toList()
		);
	}
}
