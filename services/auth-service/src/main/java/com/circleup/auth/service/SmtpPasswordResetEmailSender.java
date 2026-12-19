package com.circleup.auth.service;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * Production SMTP implementation for password reset delivery.
 * Never logs raw reset tokens or recipient addresses.
 */
@Component
@Profile("prod")
@ConditionalOnProperty(prefix = "circleup.mail", name = "enabled", havingValue = "true")
public class SmtpPasswordResetEmailSender implements PasswordResetEmailSender {

	private final SmtpEmailClient smtpEmailClient;

	public SmtpPasswordResetEmailSender(SmtpEmailClient smtpEmailClient) {
		this.smtpEmailClient = smtpEmailClient;
	}

	@Override
	public void sendPasswordResetEmail(String recipientEmail, String resetUrl, Instant expiresAt) {
		String subject = "Reset your CircleUp password";
		String body = "A password reset was requested for your CircleUp account. Use the link below:\n\n"
				+ resetUrl
				+ "\n\nThis link expires at " + expiresAt + " UTC.\n"
				+ "If you did not request a password reset, you can safely ignore this email.";
		smtpEmailClient.sendPlainText(recipientEmail, subject, body, "password_reset");
	}
}
