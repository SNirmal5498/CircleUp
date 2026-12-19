package com.circleup.expense.api.dto;

import com.circleup.expense.domain.Expense;
import com.circleup.expense.domain.SplitType;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * API response representation of a group expense and its participant splits.
 */
public record ExpenseResponse(
		UUID id,
		UUID groupId,
		String description,
		BigDecimal totalAmount,
		SplitType splitType,
		UUID paidByUserId,
		LocalDate expenseDate,
		Instant createdAt,
		Instant updatedAt,
		List<ExpenseSplitResponse> splits) {

	public static ExpenseResponse from(Expense expense) {
		List<ExpenseSplitResponse> splitResponses = expense.getSplits().stream()
				.map(ExpenseSplitResponse::from)
				.toList();
		return new ExpenseResponse(
				expense.getId(),
				expense.getGroupId(),
				expense.getDescription(),
				expense.getTotalAmount(),
				expense.getSplitType(),
				expense.getPaidByUserId(),
				expense.getExpenseDate(),
				expense.getCreatedAt(),
				expense.getUpdatedAt(),
				splitResponses
		);
	}
}
