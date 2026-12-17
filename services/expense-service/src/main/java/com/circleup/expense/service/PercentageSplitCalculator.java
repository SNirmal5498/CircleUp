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
 * Calculates {@link ExpenseSplit} allocations from participant percentages summing to 100.00%.
 */
@Component
public class PercentageSplitCalculator {

	private static final BigDecimal ONE_HUNDRED = new BigDecimal("100.00");
	private static final BigDecimal ONE_CENT = new BigDecimal("0.01");

	/**
	 * Validates that participant percentages sum to 100.00% and produces 2-decimal shares
	 * whose total always equals {@code totalAmount} exactly.
	 */
	public List<ExpenseSplit> calculate(
			BigDecimal totalAmount,
			UUID paidByUserId,
			List<PercentageSplitShare> allocations) {
		Objects.requireNonNull(paidByUserId, "Paid by user ID must not be null");
		BigDecimal normalizedTotal = SplitValidationSupport.requirePositiveTotal(totalAmount);
		SplitValidationSupport.requireUniqueParticipants(allocations, PercentageSplitShare::userId);

		List<BigDecimal> normalizedPercentages = new ArrayList<>(allocations.size());
		for (PercentageSplitShare allocation : allocations) {
			if (allocation.percentage() == null) {
				throw new IllegalArgumentException("Share percentage must not be null");
			}
			BigDecimal normalizedPct = MoneyPolicy.round(allocation.percentage());
			if (normalizedPct.compareTo(BigDecimal.ZERO) < 0 || normalizedPct.compareTo(ONE_HUNDRED) > 0) {
				throw new IllegalArgumentException("Share percentage must be between 0.00 and 100.00");
			}
			normalizedPercentages.add(normalizedPct);
		}

		BigDecimal totalPercentage = MoneyPolicy.sum(normalizedPercentages);
		if (totalPercentage.compareTo(ONE_HUNDRED) != 0) {
			throw new IllegalArgumentException(
					"Sum of split percentages (" + totalPercentage + ") must equal 100.00"
			);
		}

		List<BigDecimal> shares = new ArrayList<>(allocations.size());
		for (BigDecimal pct : normalizedPercentages) {
			BigDecimal rawShare = normalizedTotal
					.multiply(pct)
					.divide(ONE_HUNDRED, MoneyPolicy.CURRENCY_SCALE, MoneyPolicy.ROUNDING_MODE);
			shares.add(rawShare);
		}

		adjustRoundingRemainder(shares, normalizedPercentages, normalizedTotal);

		List<ExpenseSplit> splits = new ArrayList<>(allocations.size());
		for (int i = 0; i < allocations.size(); i++) {
			UUID participantId = allocations.get(i).userId();
			splits.add(SplitValidationSupport.createSplit(
					participantId,
					shares.get(i),
					paidByUserId,
					normalizedTotal,
					normalizedPercentages.get(i)
			));
		}
		return splits;
	}

	private void adjustRoundingRemainder(
			List<BigDecimal> shares,
			List<BigDecimal> percentages,
			BigDecimal expectedTotal) {
		BigDecimal currentSum = MoneyPolicy.sum(shares);
		int diffCents = expectedTotal.subtract(currentSum)
				.movePointRight(MoneyPolicy.CURRENCY_SCALE)
				.intValueExact();
		if (diffCents == 0) {
			return;
		}

		int size = shares.size();
		int index = 0;
		while (diffCents > 0) {
			if (percentages.get(index).compareTo(BigDecimal.ZERO) > 0) {
				shares.set(index, shares.get(index).add(ONE_CENT));
				diffCents--;
			}
			index = (index + 1) % size;
		}
		while (diffCents < 0) {
			if (shares.get(index).compareTo(ONE_CENT) >= 0) {
				shares.set(index, shares.get(index).subtract(ONE_CENT));
				diffCents++;
			}
			index = (index + 1) % size;
		}
	}
}
