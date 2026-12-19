package com.circleup.media.service;

/**
 * Raised when an authenticated user is not authorized for the target group or resource.
 */
public class GroupAccessDeniedException extends RuntimeException {

	public GroupAccessDeniedException(String message) {
		super(message);
	}
}
