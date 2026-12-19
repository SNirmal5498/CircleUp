package com.circleup.expense.service;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Input allocation specifying a percentage share for one participant.
 */
public record PercentageSplitShare(UUID userId, BigDecimal percentage) {
}
