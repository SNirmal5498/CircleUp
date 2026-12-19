package com.circleup.expense.service;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Input allocation specifying an explicit monetary share for one participant.
 */
public record FixedSplitShare(UUID userId, BigDecimal amount) {
}
