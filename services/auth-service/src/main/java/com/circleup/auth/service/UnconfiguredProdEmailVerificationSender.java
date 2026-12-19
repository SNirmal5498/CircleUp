package com.circleup.auth.service;

import com.circleup.auth.exception.EmailDeliveryException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * Fail-fast production fallback preventing silent token logging or false delivery success
 * when no real SMTP / email provider bean is configured.
 */
@Component
@Profile("prod")
@ConditionalOnProperty(prefix = "circleup.mail", name = "enabled", havingValue = "false", matchIfMissing = true)
public class UnconfiguredProdEmailVerificationSender implements EmailVerificationSender {

	@Override
	public void sendVerificationEmail(String recipientEmail, String verificationUrl, Instant expiresAt) {
		throw new EmailDeliveryException(
				"Email delivery provider is not configured. Please try again later."
		);
	}
}
