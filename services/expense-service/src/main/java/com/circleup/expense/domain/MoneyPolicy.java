package com.circleup.expense.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Central monetary rounding and equal-split policy for the Expense Service.
 *
 * <p>Policy rules:
 * <ul>
 *   <li>All currency values use {@link BigDecimal} with scale {@code 2}.</li>
 *   <li>Standard rounding uses {@link RoundingMode#HALF_UP}.</li>
 *   <li>Equal splits divide into a 2-decimal base share rounded down and distribute
 *       any remainder cents ({@code 0.01}) one by one from the first participant onward
 *       so the sum of shares always equals the original expense total exactly.</li>
 * </ul>
 */
public final class MoneyPolicy {

	public static final int CURRENCY_SCALE = 2;
	public static final RoundingMode ROUNDING_MODE = RoundingMode.HALF_UP;
	public static final BigDecimal ZERO = BigDecimal.ZERO.setScale(CURRENCY_SCALE, ROUNDING_MODE);
	private static final BigDecimal ONE_CENT = new BigDecimal("0.01");

	private MoneyPolicy() {
	}

	/**
	 * Rounds a monetary value to 2 decimal places using {@link RoundingMode#HALF_UP}.
	 */
	public static BigDecimal round(BigDecimal amount) {
		Objects.requireNonNull(amount, "Monetary amount must not be null");
		return amount.setScale(CURRENCY_SCALE, ROUNDING_MODE);
	}

	/**
	 * Splits a positive total equally across {@code participantCount} participants.
	 * The returned shares always have scale 2 and sum exactly to the normalized total.
	 */
	public static List<BigDecimal> splitEqually(BigDecimal totalAmount, int participantCount) {
		Objects.requireNonNull(totalAmount, "Total amount must not be null");
		if (participantCount <= 0) {
			throw new IllegalArgumentException("Participant count must be at least 1");
		}

		BigDecimal normalizedTotal = round(totalAmount);
		if (normalizedTotal.compareTo(BigDecimal.ZERO) <= 0) {
			throw new IllegalArgumentException("Total amount must be greater than 0.00");
		}

		BigDecimal count = BigDecimal.valueOf(participantCount);
		BigDecimal baseShare = normalizedTotal.divide(count, CURRENCY_SCALE, RoundingMode.DOWN);
		BigDecimal distributedBaseTotal = baseShare.multiply(count);
		BigDecimal remainder = normalizedTotal.subtract(distributedBaseTotal);
		int remainderCents = remainder.movePointRight(CURRENCY_SCALE).intValueExact();

		List<BigDecimal> shares = new ArrayList<>(participantCount);
		for (int i = 0; i < participantCount; i++) {
			BigDecimal share = i < remainderCents ? baseShare.add(ONE_CENT) : baseShare;
			shares.add(share);
		}
		return shares;
	}

	/**
	 * Sums monetary values using 2-decimal precision.
	 */
	public static BigDecimal sum(List<BigDecimal> amounts) {
		Objects.requireNonNull(amounts, "Amounts list must not be null");
		BigDecimal total = ZERO;
		for (BigDecimal amount : amounts) {
			Objects.requireNonNull(amount, "Monetary amount in list must not be null");
			total = total.add(round(amount));
		}
		return round(total);
	}
}
