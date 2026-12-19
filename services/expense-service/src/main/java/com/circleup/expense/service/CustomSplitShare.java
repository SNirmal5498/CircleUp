package com.circleup.expense.service;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Input allocation specifying a manually assigned custom monetary share for one participant.
 */
public record CustomSplitShare(UUID userId, BigDecimal amount) {
}
