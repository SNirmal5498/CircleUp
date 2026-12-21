package com.circleup.expense.api.dto;

import com.circleup.expense.domain.SplitType;
import com.circleup.expense.service.SaveExpenseCommand;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Request body for creating or updating an expense.
 */
public record ExpenseRequest(
		@NotNull(message = "Group ID is required")
		UUID groupId,

		@NotBlank(message = "Description is required")
		@Size(max = 255, message = "Description must not exceed 255 characters")
		String description,

		@NotNull(message = "Total amount is required")
		@DecimalMin(value = "0.01", message = "Total amount must be at least 0.01")
		@Digits(integer = 12, fraction = 2, message = "Total amount must have at most 2 decimal places")
		BigDecimal totalAmount,

		@NotNull(message = "Split type is required")
		SplitType splitType,

		@NotNull(message = "Paid by user ID is required")
		UUID paidByUserId,

		@NotNull(message = "Expense date is required")
		LocalDate expenseDate,

		@NotEmpty(message = "At least one participant is required")
		List<@NotNull(message = "Participant split entry must not be null") @Valid ParticipantSplitRequest> participants) {

	public SaveExpenseCommand toCommand() {
		List<SaveExpenseCommand.ParticipantInput> participantInputs = participants.stream()
				.map(p -> p == null ? null : new SaveExpenseCommand.ParticipantInput(p.userId(), p.amount(), p.percentage()))
				.toList();
		return new SaveExpenseCommand(
				groupId,
				description,
				totalAmount,
				splitType,
				paidByUserId,
				expenseDate,
				participantInputs
		);
	}
}
