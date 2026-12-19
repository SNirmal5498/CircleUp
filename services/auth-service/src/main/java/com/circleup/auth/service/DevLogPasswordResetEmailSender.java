package com.circleup.auth.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * Development-only password reset email sender. Never active in the production profile.
 */
@Component
@Profile("!prod")
public class DevLogPasswordResetEmailSender implements PasswordResetEmailSender {

	private static final Logger log = LoggerFactory.getLogger(DevLogPasswordResetEmailSender.class);

	@Override
	public void sendPasswordResetEmail(String recipientEmail, String resetUrl, Instant expiresAt) {
		log.info("[DEV ONLY] Password reset email queued for expiresAt={} url={}", expiresAt, resetUrl);
	}
}
