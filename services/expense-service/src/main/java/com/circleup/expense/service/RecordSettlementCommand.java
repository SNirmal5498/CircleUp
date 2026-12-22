package com.circleup.expense.service;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Command payload for recording a settlement payment between a debtor and a creditor.
 */
public record RecordSettlementCommand(
		UUID groupId,
		UUID fromUserId,
		UUID toUserId,
		BigDecimal amount,
		String note,
		String idempotencyKey,
		UUID recordedByUserId) {
}
