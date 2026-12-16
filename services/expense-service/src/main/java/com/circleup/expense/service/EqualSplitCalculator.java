package com.circleup.expense.service;

import com.circleup.expense.domain.ExpenseSplit;
import com.circleup.expense.domain.MoneyPolicy;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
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
		Objects.requireNonNull(totalAmount, "Total amount must not be null");
		Objects.requireNonNull(paidByUserId, "Paid by user ID must not be null");
		if (participantUserIds == null || participantUserIds.isEmpty()) {
			throw new IllegalArgumentException("At least one participant user ID is required");
		}

		Set<UUID> uniqueParticipants = new HashSet<>();
		for (UUID userId : participantUserIds) {
			if (userId == null) {
				throw new IllegalArgumentException("Participant user IDs must not contain null");
			}
			if (!uniqueParticipants.add(userId)) {
				throw new IllegalArgumentException("Duplicate participant user ID: " + userId);
			}
		}

		BigDecimal normalizedTotal = MoneyPolicy.round(totalAmount);
		List<BigDecimal> shares = MoneyPolicy.splitEqually(normalizedTotal, participantUserIds.size());

		List<ExpenseSplit> splits = new ArrayList<>(participantUserIds.size());
		for (int i = 0; i < participantUserIds.size(); i++) {
			UUID participantId = participantUserIds.get(i);
			BigDecimal paidAmount = participantId.equals(paidByUserId) ? normalizedTotal : MoneyPolicy.ZERO;
			splits.add(new ExpenseSplit(participantId, shares.get(i), paidAmount, null));
		}
		return splits;
	}
}
