package com.circleup.media.service;

/**
 * Raised when a requested resource does not exist.
 */
public class ResourceNotFoundException extends RuntimeException {

	public ResourceNotFoundException(String message) {
		super(message);
	}
}
