package com.circleup.auth.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * Development-only password reset email sender used only when SMTP is disabled.
 * Never active in the production profile.
 */
@Component
@Profile("!prod")
@ConditionalOnProperty(prefix = "circleup.mail", name = "enabled", havingValue = "false", matchIfMissing = true)
public class DevLogPasswordResetEmailSender implements PasswordResetEmailSender {

	private static final Logger log = LoggerFactory.getLogger(DevLogPasswordResetEmailSender.class);

	@Override
	public void sendPasswordResetEmail(String recipientEmail, String resetUrl, Instant expiresAt) {
		log.info("[DEV ONLY] Password reset email queued for expiresAt={} url={}", expiresAt, resetUrl);
	}
}
