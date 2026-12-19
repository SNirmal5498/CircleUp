package com.circleup.media.service;

/**
 * Raised when an operation conflicts with existing resource state.
 */
public class ResourceConflictException extends RuntimeException {

	public ResourceConflictException(String message) {
		super(message);
	}
}
