package com.circleup.expense.api.dto;

import com.circleup.expense.domain.BalanceStatus;
import com.circleup.expense.service.BalanceService;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Net balance summary for a single participant within a group.
 */
public record ParticipantBalanceResponse(
		UUID userId,
		BigDecimal totalPaid,
		BigDecimal totalShare,
		BigDecimal totalSettlementsPaid,
		BigDecimal totalSettlementsReceived,
		BigDecimal netBalance,
		BalanceStatus status) {

	public static ParticipantBalanceResponse from(BalanceService.ParticipantBalance balance) {
		return new ParticipantBalanceResponse(
				balance.userId(),
				balance.totalPaid(),
				balance.totalShare(),
				balance.totalSettlementsPaid(),
				balance.totalSettlementsReceived(),
				balance.netBalance(),
				balance.status()
		);
	}
}
