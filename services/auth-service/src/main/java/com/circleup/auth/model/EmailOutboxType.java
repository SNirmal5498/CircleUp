package com.circleup.auth.model;

/**
 * Supported transactional email types persisted in {@code auth.email_outbox}.
 */
public enum EmailOutboxType {
	EMAIL_VERIFICATION,
	PASSWORD_RESET
}
