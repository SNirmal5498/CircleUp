package com.circleup.expense.service;

import com.circleup.expense.domain.ExpenseSplit;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Calculates and validates {@link ExpenseSplit} allocations for manually assigned custom amounts.
 */
@Component
public class CustomSplitCalculator {

	/**
	 * Validates that manually assigned non-negative participant amounts sum exactly to {@code totalAmount}.
	 */
	public List<ExpenseSplit> calculate(
			BigDecimal totalAmount,
			UUID paidByUserId,
			List<CustomSplitShare> allocations) {
		return SplitValidationSupport.calculateManualAmountSplits(
				totalAmount,
				paidByUserId,
				allocations,
				CustomSplitShare::userId,
				CustomSplitShare::amount,
				"Custom split amount"
		);
	}
}
