package com.circleup.auth.service;

import com.circleup.auth.config.EmailVerificationProperties;
import com.circleup.auth.exception.EmailDeliveryException;
import com.circleup.auth.exception.InvalidVerificationTokenException;
import com.circleup.auth.model.AuthUser;
import com.circleup.auth.model.EmailVerificationToken;
import com.circleup.auth.repository.AuthUserRepository;
import com.circleup.auth.repository.EmailVerificationTokenRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Objects;

/**
 * Manages single-use SHA-256 hashed email verification tokens and pluggable delivery.
 * Never persists or logs raw verification tokens.
 */
@Service
public class EmailVerificationService {

	private static final int TOKEN_BYTES = 32;
	private static final String INVALID_TOKEN_MESSAGE = "Verification token is invalid or expired.";
	private static final Logger log = LoggerFactory.getLogger(EmailVerificationService.class);

	private final AuthUserRepository authUserRepository;
	private final EmailVerificationTokenRepository tokenRepository;
	private final EmailVerificationSender emailSender;
	private final EmailVerificationProperties properties;
	private final TransactionTemplate requiresNewTx;
	private final Clock clock;
	private final SecureRandom secureRandom = new SecureRandom();

	@Autowired
	public EmailVerificationService(
			AuthUserRepository authUserRepository,
			EmailVerificationTokenRepository tokenRepository,
			EmailVerificationSender emailSender,
			EmailVerificationProperties properties,
			PlatformTransactionManager transactionManager
	) {
		this(
				authUserRepository,
				tokenRepository,
				emailSender,
				properties,
				createRequiresNewTemplate(transactionManager),
				Clock.systemUTC()
		);
	}

	public EmailVerificationService(
			AuthUserRepository authUserRepository,
			EmailVerificationTokenRepository tokenRepository,
			EmailVerificationSender emailSender,
			EmailVerificationProperties properties
	) {
		this(authUserRepository, tokenRepository, emailSender, properties, null, Clock.systemUTC());
	}

	public EmailVerificationService(
			AuthUserRepository authUserRepository,
			EmailVerificationTokenRepository tokenRepository,
			EmailVerificationSender emailSender,
			EmailVerificationProperties properties,
			Clock clock
	) {
		this(authUserRepository, tokenRepository, emailSender, properties, null, clock);
	}

	public EmailVerificationService(
			AuthUserRepository authUserRepository,
			EmailVerificationTokenRepository tokenRepository,
			EmailVerificationSender emailSender,
			EmailVerificationProperties properties,
			TransactionTemplate requiresNewTx,
			Clock clock
	) {
		this.authUserRepository = Objects.requireNonNull(authUserRepository, "authUserRepository must not be null");
		this.tokenRepository = Objects.requireNonNull(tokenRepository, "tokenRepository must not be null");
		this.emailSender = Objects.requireNonNull(emailSender, "emailSender must not be null");
		this.properties = Objects.requireNonNull(properties, "properties must not be null");
		this.requiresNewTx = requiresNewTx;
		this.clock = Objects.requireNonNull(clock, "clock must not be null");
	}

	private static TransactionTemplate createRequiresNewTemplate(PlatformTransactionManager transactionManager) {
		if (transactionManager == null) {
			return null;
		}
		TransactionTemplate template = new TransactionTemplate(transactionManager);
		template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
		return template;
	}

	/**
	 * Best-effort verification token issuance triggered after registration so registration
	 * still succeeds when SMTP is unconfigured in local/staging environments.
	 */
	@Transactional
	public void issueAfterRegistration(AuthUser user) {
		if (!properties.isEnabled() || user == null || user.isEmailVerified()) {
			return;
		}
		try {
			issueAndSendVerification(user);
		} catch (EmailDeliveryException ex) {
			log.warn("Verification email delivery failed after registration ({})", ex.getClass().getSimpleName());
		}
	}

	/**
	 * Invalidates any existing unconsumed tokens for the user, persists a new SHA-256 hashed
	 * token, and dispatches the verification link through the configured sender.
	 */
	@Transactional
	public void issueAndSendVerification(AuthUser user) {
		if (!properties.isEnabled() || user == null || user.isEmailVerified()) {
			return;
		}

		Instant now = clock.instant();
		tokenRepository.invalidateActiveTokensForUser(user.getId(), now);

		String rawToken = generateOpaqueToken();
		String tokenHash = sha256Hex(rawToken);
		Instant expiresAt = now.plus(properties.getTokenExpiration());

		EmailVerificationToken entity = new EmailVerificationToken(user, tokenHash, expiresAt, now);
		tokenRepository.saveAndFlush(entity);

		String verificationUrl = buildVerificationUrl(rawToken);
		emailSender.sendVerificationEmail(user.getEmail(), verificationUrl, expiresAt);
	}

	/**
	 * Atomically consumes an active single-use verification token and marks the user email_verified=true.
	 */
	@Transactional
	public void verifyEmail(String rawToken) {
		if (rawToken == null || rawToken.isBlank()) {
			throw new InvalidVerificationTokenException(INVALID_TOKEN_MESSAGE);
		}

		String tokenHash = sha256Hex(rawToken.trim());
		Instant now = clock.instant();

		int updated = tokenRepository.consumeActiveToken(tokenHash, now);
		if (updated != 1) {
			throw new InvalidVerificationTokenException(INVALID_TOKEN_MESSAGE);
		}

		EmailVerificationToken consumed = tokenRepository.findByTokenHash(tokenHash)
				.orElseThrow(() -> new InvalidVerificationTokenException(INVALID_TOKEN_MESSAGE));

		AuthUser user = consumed.getUser();
		if (!user.isEmailVerified()) {
			user.setEmailVerified(true);
			authUserRepository.saveAndFlush(user);
		}
	}

	/**
	 * Issues a fresh verification token only if an unverified account exists.
	 * Runs the token invalidation, insertion, and email dispatch inside an isolated REQUIRES_NEW
	 * transaction so an EmailDeliveryException rolls back cleanly without invalidating a
	 * previously valid token or persisting an undelivered orphan token.
	 * Returns silently for unknown accounts, already-verified accounts, and delivery failures
	 * so callers always return a uniform 202 response without leaking account existence.
	 */
	public void resendVerification(String rawEmail) {
		if (!properties.isEnabled() || rawEmail == null || rawEmail.isBlank()) {
			return;
		}
		String normalizedEmail = rawEmail.trim().toLowerCase(Locale.ROOT);
		AuthUser user = authUserRepository.findByEmailIgnoreCase(normalizedEmail).orElse(null);
		if (user == null || user.isEmailVerified()) {
			return;
		}
		try {
			if (requiresNewTx != null) {
				requiresNewTx.executeWithoutResult(status -> {
					AuthUser locked = authUserRepository.findByIdForUpdate(user.getId()).orElse(null);
					if (locked == null || locked.isEmailVerified()) {
						return;
					}
					issueAndSendVerificationInternal(locked);
				});
			} else {
				issueAndSendVerificationInternal(user);
			}
		} catch (EmailDeliveryException ex) {
			log.error("Verification email delivery failed during resend ({})", ex.getClass().getSimpleName());
		}
	}

	private void issueAndSendVerificationInternal(AuthUser user) {
		Instant now = clock.instant();
		tokenRepository.invalidateActiveTokensForUser(user.getId(), now);

		String rawToken = generateOpaqueToken();
		String tokenHash = sha256Hex(rawToken);
		Instant expiresAt = now.plus(properties.getTokenExpiration());

		EmailVerificationToken entity = new EmailVerificationToken(user, tokenHash, expiresAt, now);
		tokenRepository.saveAndFlush(entity);

		String verificationUrl = buildVerificationUrl(rawToken);
		emailSender.sendVerificationEmail(user.getEmail(), verificationUrl, expiresAt);
	}

	private String generateOpaqueToken() {
		byte[] bytes = new byte[TOKEN_BYTES];
		secureRandom.nextBytes(bytes);
		return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
	}

	private String buildVerificationUrl(String rawToken) {
		String base = properties.getVerificationBaseUrl().trim();
		String separator = base.contains("?") ? "&" : "?";
		return base + separator + "token=" + URLEncoder.encode(rawToken, StandardCharsets.UTF_8);
	}

	public static String sha256Hex(String value) {
		try {
			MessageDigest digest = MessageDigest.getInstance("SHA-256");
			return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
		} catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException("SHA-256 algorithm unavailable.", ex);
		}
	}
}
