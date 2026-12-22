package com.circleup.media.client;

/**
 * Raised when Group Service membership verification cannot be performed.
 */
public class GroupMembershipUnavailableException extends RuntimeException {

	public GroupMembershipUnavailableException(String message) {
		super(message);
	}

	public GroupMembershipUnavailableException(String message, Throwable cause) {
		super(message, cause);
	}
}
