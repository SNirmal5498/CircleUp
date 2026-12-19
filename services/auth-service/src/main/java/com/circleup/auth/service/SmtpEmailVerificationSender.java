package com.circleup.auth.service;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * Production SMTP implementation for email verification delivery.
 * Never logs raw verification tokens or recipient addresses.
 */
@Component
@Profile("prod")
@ConditionalOnProperty(prefix = "circleup.mail", name = "enabled", havingValue = "true")
public class SmtpEmailVerificationSender implements EmailVerificationSender {

	private final SmtpEmailClient smtpEmailClient;

	public SmtpEmailVerificationSender(SmtpEmailClient smtpEmailClient) {
		this.smtpEmailClient = smtpEmailClient;
	}

	@Override
	public void sendVerificationEmail(String recipientEmail, String verificationUrl, Instant expiresAt) {
		String subject = "Verify your CircleUp email address";
		String body = "Please verify your CircleUp email address using the link below:\n\n"
				+ verificationUrl
				+ "\n\nThis link expires at " + expiresAt + " UTC.\n"
				+ "If you did not create a CircleUp account, you can ignore this email.";
		smtpEmailClient.sendPlainText(recipientEmail, subject, body, "email_verification");
	}
}
