package com.circleup.expense.api.dto;

import com.circleup.expense.service.RecordSettlementCommand;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Request body for recording a partial or full settlement payment between group members.
 */
public record CreateSettlementRequest(
		@NotNull(message = "Group ID is required")
		UUID groupId,

		@NotNull(message = "From user ID is required")
		UUID fromUserId,

		@NotNull(message = "To user ID is required")
		UUID toUserId,

		@NotNull(message = "Settlement amount is required")
		@DecimalMin(value = "0.01", message = "Settlement amount must be at least 0.01")
		@Digits(integer = 12, fraction = 2, message = "Settlement amount must have at most 2 decimal places")
		BigDecimal amount,

		@Size(max = 255, message = "Settlement note must not exceed 255 characters")
		String note,

		@Size(max = 100, message = "Idempotency key must not exceed 100 characters")
		String idempotencyKey) {

	public RecordSettlementCommand toCommand(UUID recordedByUserId) {
		return new RecordSettlementCommand(
				groupId,
				fromUserId,
				toUserId,
				amount,
				note,
				idempotencyKey,
				recordedByUserId
		);
	}
}
