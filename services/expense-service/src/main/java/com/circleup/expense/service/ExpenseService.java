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
 * Application service for managing group expenses and splits.
 */
@Service
@Transactional
public class ExpenseService {

	private final ExpenseRepository expenseRepository;
	private final EqualSplitCalculator equalSplitCalculator;
	private final FixedSplitCalculator fixedSplitCalculator;
	private final PercentageSplitCalculator percentageSplitCalculator;

	public ExpenseService(
			ExpenseRepository expenseRepository,
			EqualSplitCalculator equalSplitCalculator,
			FixedSplitCalculator fixedSplitCalculator,
			PercentageSplitCalculator percentageSplitCalculator) {
		this.expenseRepository = expenseRepository;
		this.equalSplitCalculator = equalSplitCalculator;
		this.fixedSplitCalculator = fixedSplitCalculator;
		this.percentageSplitCalculator = percentageSplitCalculator;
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
		validateExpenseMetadata(groupId, description, expenseDate);
		BigDecimal normalizedTotal = MoneyPolicy.round(totalAmount);
		List<ExpenseSplit> splits = equalSplitCalculator.calculate(
				normalizedTotal,
				paidByUserId,
				participantUserIds
		);
		return saveExpenseWithSplits(groupId, description, normalizedTotal, SplitType.EQUAL, paidByUserId, expenseDate, splits);
	}

	/**
	 * Creates and persists a new group expense using explicit fixed member amounts.
	 */
	public Expense createFixedExpense(
			UUID groupId,
			String description,
			BigDecimal totalAmount,
			UUID paidByUserId,
			LocalDate expenseDate,
			List<FixedSplitShare> allocations) {
		validateExpenseMetadata(groupId, description, expenseDate);
		BigDecimal normalizedTotal = MoneyPolicy.round(totalAmount);
		List<ExpenseSplit> splits = fixedSplitCalculator.calculate(
				normalizedTotal,
				paidByUserId,
				allocations
		);
		return saveExpenseWithSplits(groupId, description, normalizedTotal, SplitType.FIXED, paidByUserId, expenseDate, splits);
	}

	/**
	 * Creates and persists a new group expense split by participant percentages summing to 100.00%.
	 */
	public Expense createPercentageExpense(
			UUID groupId,
			String description,
			BigDecimal totalAmount,
			UUID paidByUserId,
			LocalDate expenseDate,
			List<PercentageSplitShare> allocations) {
		validateExpenseMetadata(groupId, description, expenseDate);
		BigDecimal normalizedTotal = MoneyPolicy.round(totalAmount);
		List<ExpenseSplit> splits = percentageSplitCalculator.calculate(
				normalizedTotal,
				paidByUserId,
				allocations
		);
		return saveExpenseWithSplits(groupId, description, normalizedTotal, SplitType.PERCENTAGE, paidByUserId, expenseDate, splits);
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

	private void validateExpenseMetadata(UUID groupId, String description, LocalDate expenseDate) {
		Objects.requireNonNull(groupId, "Group ID must not be null");
		Objects.requireNonNull(expenseDate, "Expense date must not be null");
		if (description == null || description.isBlank()) {
			throw new IllegalArgumentException("Expense description must not be blank");
		}
	}

	private Expense saveExpenseWithSplits(
			UUID groupId,
			String description,
			BigDecimal normalizedTotal,
			SplitType splitType,
			UUID paidByUserId,
			LocalDate expenseDate,
			List<ExpenseSplit> splits) {
		Expense expense = new Expense(
				groupId,
				description.trim(),
				normalizedTotal,
				splitType,
				paidByUserId,
				expenseDate
		);
		for (ExpenseSplit split : splits) {
			expense.addSplit(split);
		}
		return expenseRepository.save(expense);
	}
}
