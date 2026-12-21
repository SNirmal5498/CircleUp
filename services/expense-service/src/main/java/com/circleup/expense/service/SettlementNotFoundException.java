package com.circleup.expense.service;

import java.util.UUID;

/**
 * Thrown when a requested settlement record does not exist.
 */
public class SettlementNotFoundException extends RuntimeException {

	public SettlementNotFoundException(UUID settlementId) {
		super("Settlement not found: " + settlementId);
	}
}
