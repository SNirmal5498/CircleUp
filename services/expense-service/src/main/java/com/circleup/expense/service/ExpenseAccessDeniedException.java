package com.circleup.expense.service;

/**
 * Thrown when an acting user is not permitted to perform a financial operation.
 */
public class ExpenseAccessDeniedException extends RuntimeException {

	public ExpenseAccessDeniedException(String message) {
		super(message);
	}
}
