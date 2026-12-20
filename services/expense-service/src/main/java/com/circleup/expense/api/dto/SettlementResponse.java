package com.circleup.expense.api.dto;

import com.circleup.expense.domain.Settlement;
import com.circleup.expense.domain.SettlementStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * API response representation of a persisted settlement payment record.
 */
public record SettlementResponse(
		UUID id,
		UUID groupId,
		UUID fromUserId,
		UUID toUserId,
		BigDecimal amount,
		SettlementStatus status,
		String note,
		String idempotencyKey,
		UUID recordedByUserId,
		Instant settledAt,
		Instant createdAt) {

	public static SettlementResponse from(Settlement settlement) {
		return new SettlementResponse(
				settlement.getId(),
				settlement.getGroupId(),
				settlement.getFromUserId(),
				settlement.getToUserId(),
				settlement.getAmount(),
				settlement.getStatus(),
				settlement.getNote(),
				settlement.getIdempotencyKey(),
				settlement.getRecordedByUserId(),
				settlement.getSettledAt(),
				settlement.getCreatedAt()
		);
	}
}
