package com.circleup.expense.service;

import java.util.UUID;

/**
 * Thrown when a requested expense record does not exist.
 */
public class ExpenseNotFoundException extends RuntimeException {

	public ExpenseNotFoundException(UUID expenseId) {
		super("Expense not found: " + expenseId);
	}
}
