package com.circleup.expense.service;

import com.circleup.expense.domain.ExpenseSplit;
import com.circleup.expense.domain.MoneyPolicy;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

/**
 * Shared validation and split-assembly helpers used by expense split calculators.
 */
final class SplitValidationSupport {

	private SplitValidationSupport() {
	}

	static BigDecimal requirePositiveTotal(BigDecimal totalAmount) {
		Objects.requireNonNull(totalAmount, "Total amount must not be null");
		BigDecimal normalized = MoneyPolicy.round(totalAmount);
		if (normalized.compareTo(BigDecimal.ZERO) <= 0) {
			throw new IllegalArgumentException("Total amount must be greater than 0.00");
		}
		return normalized;
	}

	static <T> void requireUniqueParticipants(List<T> entries, Function<T, UUID> userIdExtractor) {
		if (entries == null || entries.isEmpty()) {
			throw new IllegalArgumentException("At least one participant split is required");
		}
		Set<UUID> seenUserIds = new HashSet<>();
		for (T entry : entries) {
			if (entry == null) {
				throw new IllegalArgumentException("Participant split entries must not contain null");
			}
			UUID userId = userIdExtractor.apply(entry);
			if (userId == null) {
				throw new IllegalArgumentException("Participant user IDs must not contain null");
			}
			if (!seenUserIds.add(userId)) {
				throw new IllegalArgumentException("Duplicate participant user ID: " + userId);
			}
		}
	}

	static ExpenseSplit createSplit(
			UUID participantId,
			BigDecimal shareAmount,
			UUID paidByUserId,
			BigDecimal normalizedTotal,
			BigDecimal sharePercentage) {
		BigDecimal paidAmount = participantId.equals(paidByUserId) ? normalizedTotal : MoneyPolicy.ZERO;
		return new ExpenseSplit(participantId, shareAmount, paidAmount, sharePercentage);
	}
}
