package com.circleup.auth.service;

import com.circleup.auth.config.PasswordResetProperties;
import com.circleup.auth.exception.EmailDeliveryException;
import com.circleup.auth.exception.InvalidPasswordResetTokenException;
import com.circleup.auth.model.AuthUser;
import com.circleup.auth.model.PasswordResetToken;
import com.circleup.auth.repository.AuthUserRepository;
import com.circleup.auth.repository.PasswordResetTokenRepository;
import com.circleup.auth.security.AccessTokenVersionStore;
import com.circleup.auth.security.RefreshTokenStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.Locale;
import java.util.Objects;

/**
 * Manages single-use SHA-256 hashed password-reset tokens, atomic consumption,
 * BCrypt password updates, and full refresh-token family revocation.
 * Never persists or logs raw tokens, emails, or passwords.
 */
@Service
public class PasswordResetService {

	private static final int TOKEN_BYTES = 32;
	private static final String INVALID_TOKEN_MESSAGE = "Password reset token is invalid or expired.";
	private static final Logger log = LoggerFactory.getLogger(PasswordResetService.class);

	private final AuthUserRepository authUserRepository;
	private final PasswordResetTokenRepository tokenRepository;
	private final PasswordEncoder passwordEncoder;
	private final RefreshTokenStore refreshTokenStore;
	private final AccessTokenVersionStore tokenVersionStore;
	private final PasswordResetEmailSender emailSender;
	private final PasswordResetProperties properties;
	private final Clock clock;
	private final SecureRandom secureRandom = new SecureRandom();

	public PasswordResetService(
			AuthUserRepository authUserRepository,
			PasswordResetTokenRepository tokenRepository,
			PasswordEncoder passwordEncoder,
			RefreshTokenStore refreshTokenStore,
			PasswordResetEmailSender emailSender,
			PasswordResetProperties properties
	) {
		this(
				authUserRepository,
				tokenRepository,
				passwordEncoder,
				refreshTokenStore,
				null,
				emailSender,
				properties,
				Clock.systemUTC()
		);
	}

	@Autowired
	public PasswordResetService(
			AuthUserRepository authUserRepository,
			PasswordResetTokenRepository tokenRepository,
			PasswordEncoder passwordEncoder,
			RefreshTokenStore refreshTokenStore,
			AccessTokenVersionStore tokenVersionStore,
			PasswordResetEmailSender emailSender,
			PasswordResetProperties properties
	) {
		this(
				authUserRepository,
				tokenRepository,
				passwordEncoder,
				refreshTokenStore,
				tokenVersionStore,
				emailSender,
				properties,
				Clock.systemUTC()
		);
	}

	public PasswordResetService(
			AuthUserRepository authUserRepository,
			PasswordResetTokenRepository tokenRepository,
			PasswordEncoder passwordEncoder,
			RefreshTokenStore refreshTokenStore,
			PasswordResetEmailSender emailSender,
			PasswordResetProperties properties,
			Clock clock
	) {
		this(
				authUserRepository,
				tokenRepository,
				passwordEncoder,
				refreshTokenStore,
				null,
				emailSender,
				properties,
				clock
		);
	}

	public PasswordResetService(
			AuthUserRepository authUserRepository,
			PasswordResetTokenRepository tokenRepository,
			PasswordEncoder passwordEncoder,
			RefreshTokenStore refreshTokenStore,
			AccessTokenVersionStore tokenVersionStore,
			PasswordResetEmailSender emailSender,
			PasswordResetProperties properties,
			Clock clock
	) {
		this.authUserRepository = Objects.requireNonNull(authUserRepository, "authUserRepository must not be null");
		this.tokenRepository = Objects.requireNonNull(tokenRepository, "tokenRepository must not be null");
		this.passwordEncoder = Objects.requireNonNull(passwordEncoder, "passwordEncoder must not be null");
		this.refreshTokenStore = Objects.requireNonNull(refreshTokenStore, "refreshTokenStore must not be null");
		this.tokenVersionStore = tokenVersionStore;
		this.emailSender = Objects.requireNonNull(emailSender, "emailSender must not be null");
		this.properties = Objects.requireNonNull(properties, "properties must not be null");
		this.clock = Objects.requireNonNull(clock, "clock must not be null");
	}

	/**
	 * Issues a password reset token only if an enabled account matches the email.
	 * Returns silently on unknown accounts, disabled accounts, and delivery errors
	 * so callers always return a uniform 202 response without leaking account existence.
	 */
	@Transactional
	public void requestPasswordReset(String rawEmail) {
		if (!properties.isEnabled() || rawEmail == null || rawEmail.isBlank()) {
			return;
		}

		String normalizedEmail = rawEmail.trim().toLowerCase(Locale.ROOT);
		AuthUser user = authUserRepository.findByEmailIgnoreCase(normalizedEmail).orElse(null);
		if (user == null || !user.isEnabled()) {
			return;
		}

		Instant now = clock.instant();
		tokenRepository.invalidateActiveTokensForUser(user.getId(), now);

		String rawToken = generateOpaqueToken();
		String tokenHash = EmailVerificationService.sha256Hex(rawToken);
		Instant expiresAt = now.plus(properties.getTokenExpiration());

		PasswordResetToken entity = new PasswordResetToken(user, tokenHash, expiresAt, now);
		tokenRepository.saveAndFlush(entity);

		String resetUrl = buildResetUrl(rawToken);
		try {
			emailSender.sendPasswordResetEmail(user.getEmail(), resetUrl, expiresAt);
		} catch (EmailDeliveryException ex) {
			log.error("Password reset email delivery failed ({})", ex.getClass().getSimpleName());
		}
	}

	/**
	 * Atomically consumes a valid single-use reset token, updates the user's BCrypt password hash
	 * without modifying emailVerified status, and revokes all active refresh-token families.
	 * If Redis revocation fails, the transactional database update rolls back both the password
	 * change and token consumption.
	 */
	@Transactional
	public void resetPassword(String rawToken, String newPassword) {
		if (rawToken == null || rawToken.isBlank()) {
			throw new InvalidPasswordResetTokenException(INVALID_TOKEN_MESSAGE);
		}

		String tokenHash = EmailVerificationService.sha256Hex(rawToken.trim());
		Instant now = clock.instant();

		int updated = tokenRepository.consumeActiveToken(tokenHash, now);
		if (updated != 1) {
			throw new InvalidPasswordResetTokenException(INVALID_TOKEN_MESSAGE);
		}

		PasswordResetToken consumed = tokenRepository.findByTokenHash(tokenHash)
				.orElseThrow(() -> new InvalidPasswordResetTokenException(INVALID_TOKEN_MESSAGE));

		AuthUser user = consumed.getUser();
		user.setPasswordHash(passwordEncoder.encode(newPassword));
		user.incrementTokenVersion();
		authUserRepository.saveAndFlush(user);

		refreshTokenStore.revokeAllForUser(user.getId());
		if (tokenVersionStore != null) {
			tokenVersionStore.syncUserVersion(user.getId(), user.getTokenVersion(), user.isEnabled());
		}
	}

	private String generateOpaqueToken() {
		byte[] bytes = new byte[TOKEN_BYTES];
		secureRandom.nextBytes(bytes);
		return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
	}

	private String buildResetUrl(String rawToken) {
		String base = properties.getResetBaseUrl().trim();
		String separator = base.contains("?") ? "&" : "?";
		return base + separator + "token=" + URLEncoder.encode(rawToken, StandardCharsets.UTF_8);
	}
}
