package com.circleup.auth.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * Development-only verification email sender. Never active in the production profile.
 */
@Component
@Profile("!prod")
public class DevLogEmailVerificationSender implements EmailVerificationSender {

	private static final Logger log = LoggerFactory.getLogger(DevLogEmailVerificationSender.class);

	@Override
	public void sendVerificationEmail(String recipientEmail, String verificationUrl, Instant expiresAt) {
		log.info("[DEV ONLY] Verification email queued for expiresAt={} url={}", expiresAt, verificationUrl);
	}
}
