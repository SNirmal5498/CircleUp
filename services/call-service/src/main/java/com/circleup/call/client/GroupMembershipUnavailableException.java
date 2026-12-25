package com.circleup.call.client;

/**
 * Thrown when Group Service cannot be reached or fails to verify membership (HTTP 503).
 */
public class GroupMembershipUnavailableException extends RuntimeException {

	public GroupMembershipUnavailableException(String message) {
		super(message);
	}

	public GroupMembershipUnavailableException(String message, Throwable cause) {
		super(message, cause);
	}
}
