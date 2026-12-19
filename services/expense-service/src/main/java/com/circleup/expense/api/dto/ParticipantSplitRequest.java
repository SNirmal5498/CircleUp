package com.circleup.expense.api.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Request entry representing one participant's split input.
 */
public record ParticipantSplitRequest(
		@NotNull(message = "Participant user ID is required")
		UUID userId,

		@DecimalMin(value = "0.00", message = "Split amount must not be negative")
		@Digits(integer = 12, fraction = 2, message = "Split amount must have at most 2 decimal places")
		BigDecimal amount,

		@DecimalMin(value = "0.00", message = "Split percentage must not be negative")
		@DecimalMax(value = "100.00", message = "Split percentage must not exceed 100.00")
		@Digits(integer = 3, fraction = 2, message = "Split percentage must have at most 2 decimal places")
		BigDecimal percentage) {
}
