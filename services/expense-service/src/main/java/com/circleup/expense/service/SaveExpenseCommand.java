package com.circleup.expense.service;

import com.circleup.expense.domain.SplitType;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Command payload for creating or updating an expense across all supported split types.
 */
public record SaveExpenseCommand(
		UUID groupId,
		String description,
		BigDecimal totalAmount,
		SplitType splitType,
		UUID paidByUserId,
		LocalDate expenseDate,
		List<ParticipantInput> participants) {

	/**
	 * Participant split input; amount is used for FIXED/CUSTOM and percentage for PERCENTAGE.
	 */
	public record ParticipantInput(UUID userId, BigDecimal amount, BigDecimal percentage) {
	}
}
