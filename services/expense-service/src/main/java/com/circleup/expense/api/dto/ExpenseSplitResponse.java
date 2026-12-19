package com.circleup.expense.api.dto;

import com.circleup.expense.domain.ExpenseSplit;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * API response representation of a participant's expense share.
 */
public record ExpenseSplitResponse(
		UUID id,
		UUID userId,
		BigDecimal shareAmount,
		BigDecimal paidAmount,
		BigDecimal sharePercentage) {

	public static ExpenseSplitResponse from(ExpenseSplit split) {
		return new ExpenseSplitResponse(
				split.getId(),
				split.getUserId(),
				split.getShareAmount(),
				split.getPaidAmount(),
				split.getSharePercentage()
		);
	}
}
