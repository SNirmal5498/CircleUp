package com.circleup.expense.client;

/**
 * Raised when Group Service cannot verify group membership (fail-closed 503).
 */
public class GroupMembershipUnavailableException extends RuntimeException {

	public GroupMembershipUnavailableException(String message) {
		super(message);
	}

	public GroupMembershipUnavailableException(String message, Throwable cause) {
		super(message, cause);
	}
}
