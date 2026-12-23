package com.circleup.call.livekit;

/**
 * Thrown when LiveKit is disabled, misconfigured, or unreachable (HTTP 503).
 */
public class LiveKitUnavailableException extends RuntimeException {

	public LiveKitUnavailableException(String message) {
		super(message);
	}

	public LiveKitUnavailableException(String message, Throwable cause) {
		super(message, cause);
	}
}
