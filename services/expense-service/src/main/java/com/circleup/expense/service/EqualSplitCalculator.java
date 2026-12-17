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
 * Calculates equal {@link ExpenseSplit} allocations for a group expense.
 */
@Component
public class EqualSplitCalculator {

	/**
	 * Builds equal member splits whose share amounts sum exactly to {@code totalAmount}.
	 * The participant matching {@code paidByUserId} (if included) records {@code paidAmount = totalAmount}.
	 */
	public List<ExpenseSplit> calculate(
			BigDecimal totalAmount,
			UUID paidByUserId,
			List<UUID> participantUserIds) {
		Objects.requireNonNull(paidByUserId, "Paid by user ID must not be null");
		BigDecimal normalizedTotal = SplitValidationSupport.requirePositiveTotal(totalAmount);
		SplitValidationSupport.requireUniqueParticipants(participantUserIds, id -> id);

		List<BigDecimal> shares = MoneyPolicy.splitEqually(normalizedTotal, participantUserIds.size());

		List<ExpenseSplit> splits = new ArrayList<>(participantUserIds.size());
		for (int i = 0; i < participantUserIds.size(); i++) {
			UUID participantId = participantUserIds.get(i);
			splits.add(SplitValidationSupport.createSplit(
					participantId,
					shares.get(i),
					paidByUserId,
					normalizedTotal,
					null
			));
		}
		return splits;
	}
}
