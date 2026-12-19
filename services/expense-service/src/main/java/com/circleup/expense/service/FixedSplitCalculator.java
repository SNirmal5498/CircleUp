package com.circleup.expense.service;

import com.circleup.expense.domain.ExpenseSplit;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Calculates and validates {@link ExpenseSplit} allocations for fixed split amounts.
 */
@Component
public class FixedSplitCalculator {

	/**
	 * Validates that non-negative fixed member amounts sum exactly to {@code totalAmount}.
	 */
	public List<ExpenseSplit> calculate(
			BigDecimal totalAmount,
			UUID paidByUserId,
			List<FixedSplitShare> allocations) {
		return SplitValidationSupport.calculateManualAmountSplits(
				totalAmount,
				paidByUserId,
				allocations,
				FixedSplitShare::userId,
				FixedSplitShare::amount,
				"Fixed split amount"
		);
	}
}
