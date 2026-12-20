package com.circleup.auth.exception;

/**
 * Thrown when an email outbox record references an unsupported or unknown email type.
 * Treated as a permanent (non-retryable) failure by the outbox worker.
 * Never includes payloads, tokens, or recipient details.
 */
public class UnsupportedOutboxMessageException extends RuntimeException {

	public UnsupportedOutboxMessageException(String message) {
		super(message);
	}
}
