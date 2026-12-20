package com.circleup.auth.service;

import java.time.Instant;

/**
 * Pluggable abstraction for delivering email verification links.
 */
public interface EmailVerificationSender {

	void sendVerificationEmail(String recipientEmail, String verificationUrl, Instant expiresAt);
}
