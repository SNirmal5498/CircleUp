package com.circleup.expense.service;

import com.circleup.expense.domain.ExpenseSplit;
import com.circleup.expense.domain.MoneyPolicy;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Calculates and validates {@link ExpenseSplit} allocations for fixed/custom split amounts.
 */
@Component
public class FixedSplitCalculator {

	/**
	 * Validates that non-negative custom member amounts sum exactly to {@code totalAmount}.
	 */
	public List<ExpenseSplit> calculate(
			BigDecimal totalAmount,
			UUID paidByUserId,
			List<FixedSplitShare> allocations) {
		Objects.requireNonNull(paidByUserId, "Paid by user ID must not be null");
		BigDecimal normalizedTotal = SplitValidationSupport.requirePositiveTotal(totalAmount);
		SplitValidationSupport.requireUniqueParticipants(allocations, FixedSplitShare::userId);

		List<BigDecimal> normalizedAmounts = new ArrayList<>(allocations.size());
		for (FixedSplitShare allocation : allocations) {
			if (allocation.amount() == null) {
				throw new IllegalArgumentException("Fixed split amount must not be null");
			}
			BigDecimal normalizedShare = MoneyPolicy.round(allocation.amount());
			if (normalizedShare.compareTo(BigDecimal.ZERO) < 0) {
				throw new IllegalArgumentException("Fixed split amount must not be negative");
			}
			normalizedAmounts.add(normalizedShare);
		}

		BigDecimal allocatedSum = MoneyPolicy.sum(normalizedAmounts);
		if (allocatedSum.compareTo(normalizedTotal) != 0) {
			throw new IllegalArgumentException(
					"Sum of fixed split amounts (" + allocatedSum + ") must equal total amount (" + normalizedTotal + ")"
			);
		}

		List<ExpenseSplit> splits = new ArrayList<>(allocations.size());
		for (int i = 0; i < allocations.size(); i++) {
			UUID participantId = allocations.get(i).userId();
			splits.add(SplitValidationSupport.createSplit(
					participantId,
					normalizedAmounts.get(i),
					paidByUserId,
					normalizedTotal,
					null
			));
		}
		return splits;
	}
}
