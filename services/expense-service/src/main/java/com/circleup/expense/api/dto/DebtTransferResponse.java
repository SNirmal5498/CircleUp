package com.circleup.expense.api.dto;

import com.circleup.expense.service.DebtSimplifier;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Directional debt obligation indicating {@code fromUserId} owes {@code amount} to {@code toUserId}.
 */
public record DebtTransferResponse(
		UUID fromUserId,
		UUID toUserId,
		BigDecimal amount) {

	public static DebtTransferResponse from(DebtSimplifier.SimplifiedDebt debt) {
		return new DebtTransferResponse(debt.fromUserId(), debt.toUserId(), debt.amount());
	}
}
