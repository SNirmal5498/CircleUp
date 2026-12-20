package com.circleup.auth.model;

/**
 * Lifecycle states for a message in {@code auth.email_outbox}.
 */
public enum EmailOutboxStatus {
	PENDING,
	PROCESSING,
	SENT,
	DEAD_LETTER
}
