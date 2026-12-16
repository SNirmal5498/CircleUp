package com.circleup.expense.service;

import com.circleup.expense.domain.Expense;
import com.circleup.expense.domain.ExpenseSplit;
import com.circleup.expense.domain.MoneyPolicy;
import com.circleup.expense.domain.SplitType;
import com.circleup.expense.repository.ExpenseRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Application service for managing group expenses and equal splits.
 */
@Service
@Transactional
public class ExpenseService {

	private final ExpenseRepository expenseRepository;
	private final EqualSplitCalculator equalSplitCalculator;

	public ExpenseService(
			ExpenseRepository expenseRepository,
			EqualSplitCalculator equalSplitCalculator) {
		this.expenseRepository = expenseRepository;
		this.equalSplitCalculator = equalSplitCalculator;
	}

	/**
	 * Creates and persists a new group expense split equally among {@code participantUserIds}.
	 */
	public Expense createEqualExpense(
			UUID groupId,
			String description,
			BigDecimal totalAmount,
			UUID paidByUserId,
			LocalDate expenseDate,
			List<UUID> participantUserIds) {
		Objects.requireNonNull(groupId, "Group ID must not be null");
		Objects.requireNonNull(expenseDate, "Expense date must not be null");
		if (description == null || description.isBlank()) {
			throw new IllegalArgumentException("Expense description must not be blank");
		}

		BigDecimal normalizedTotal = MoneyPolicy.round(totalAmount);
		List<ExpenseSplit> splits = equalSplitCalculator.calculate(
				normalizedTotal,
				paidByUserId,
				participantUserIds
		);

		Expense expense = new Expense(
				groupId,
				description.trim(),
				normalizedTotal,
				SplitType.EQUAL,
				paidByUserId,
				expenseDate
		);
		for (ExpenseSplit split : splits) {
			expense.addSplit(split);
		}
		return expenseRepository.save(expense);
	}

	@Transactional(readOnly = true)
	public List<Expense> getExpensesForGroup(UUID groupId) {
		Objects.requireNonNull(groupId, "Group ID must not be null");
		return expenseRepository.findByGroupIdOrderByExpenseDateDescCreatedAtDesc(groupId);
	}

	@Transactional(readOnly = true)
	public Expense getExpense(UUID expenseId) {
		Objects.requireNonNull(expenseId, "Expense ID must not be null");
		return expenseRepository.findById(expenseId)
				.orElseThrow(() -> new ExpenseNotFoundException(expenseId));
	}
}
