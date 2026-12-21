package com.circleup.expense.service;

/**
 * Thrown when a settlement request conflicts with current outstanding balances
 * or duplicates an existing idempotency key.
 */
public class SettlementConflictException extends RuntimeException {

	public SettlementConflictException(String message) {
		super(message);
	}
}
