package com.circleup.auth.exception;

/**
 * Thrown when an email outbox payload is missing, malformed, tampered with,
 * or cannot be decrypted with the active encryption key.
 * Treated as a permanent (non-retryable) failure by the outbox worker.
 * Never includes decrypted payloads, tokens, or key material in its message.
 */
public class OutboxPayloadException extends RuntimeException {

	public OutboxPayloadException(String message) {
		super(message);
	}

	public OutboxPayloadException(String message, Throwable cause) {
		super(message, cause);
	}
}
