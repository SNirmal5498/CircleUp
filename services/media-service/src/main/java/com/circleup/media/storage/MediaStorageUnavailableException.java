package com.circleup.media.storage;

/**
 * Raised when object storage is not configured or cannot be reached.
 */
public class MediaStorageUnavailableException extends RuntimeException {

	public MediaStorageUnavailableException(String message) {
		super(message);
	}

	public MediaStorageUnavailableException(String message, Throwable cause) {
		super(message, cause);
	}
}
