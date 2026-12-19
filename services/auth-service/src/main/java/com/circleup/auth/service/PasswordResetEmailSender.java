package com.circleup.auth.service;

import java.time.Instant;

/**
 * Pluggable abstraction for delivering password reset links.
 */
public interface PasswordResetEmailSender {

	void sendPasswordResetEmail(String recipientEmail, String resetUrl, Instant expiresAt);
}
