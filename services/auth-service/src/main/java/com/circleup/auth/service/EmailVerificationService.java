package com.circleup.auth.service;

import com.circleup.auth.config.EmailVerificationProperties;
import com.circleup.auth.exception.InvalidVerificationTokenException;
import com.circleup.auth.model.AuthUser;
import com.circleup.auth.model.EmailVerificationToken;
import com.circleup.auth.repository.AuthUserRepository;
import com.circleup.auth.repository.EmailVerificationTokenRepository;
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
 * Manages single-use SHA-256 hashed email verification tokens and transactional
 * outbox enqueueing. Performs zero synchronous SMTP I/O inside database transactions.
 * Never persists or logs raw verification tokens.
 */
@Service
public class EmailVerificationService {

	private static final int TOKEN_BYTES = 32;
	private static final String INVALID_TOKEN_MESSAGE = "Verification token is invalid or expired.";

	private final AuthUserRepository authUserRepository;
	private final EmailVerificationTokenRepository tokenRepository;
	private final EmailOutboxService outboxService;
	private final EmailVerificationProperties properties;
	private final TransactionTemplate requiresNewTx;
	private final Clock clock;
	private final SecureRandom secureRandom = new SecureRandom();

	@Autowired
	public EmailVerificationService(
			AuthUserRepository authUserRepository,
			EmailVerificationTokenRepository tokenRepository,
			EmailOutboxService outboxService,
			EmailVerificationProperties properties,
			PlatformTransactionManager transactionManager
	) {
		this(
				authUserRepository,
				tokenRepository,
				outboxService,
				properties,
				createRequiresNewTemplate(transactionManager),
				Clock.systemUTC()
		);
	}

	public EmailVerificationService(
			AuthUserRepository authUserRepository,
			EmailVerificationTokenRepository tokenRepository,
			EmailOutboxService outboxService,
			EmailVerificationProperties properties,
			TransactionTemplate requiresNewTx,
			Clock clock
	) {
		this.authUserRepository = Objects.requireNonNull(authUserRepository, "authUserRepository must not be null");
		this.tokenRepository = Objects.requireNonNull(tokenRepository, "tokenRepository must not be null");
		this.outboxService = Objects.requireNonNull(outboxService, "outboxService must not be null");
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
	 * Atomically creates a verification token and enqueues the verification email
	 * in the transactional outbox within the registration transaction.
	 */
	@Transactional
	public void issueAfterRegistration(AuthUser user) {
		if (!properties.isEnabled() || user == null || user.isEmailVerified()) {
			return;
		}
		issueAndEnqueueInternal(user);
	}

	/**
	 * Invalidates any existing unconsumed tokens for the user, persists a new SHA-256 hashed
	 * token, and enqueues the verification link in {@code auth.email_outbox} atomically.
	 */
	@Transactional
	public void issueAndSendVerification(AuthUser user) {
		if (!properties.isEnabled() || user == null || user.isEmailVerified()) {
			return;
		}
		issueAndEnqueueInternal(user);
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
	 * Issues a fresh verification token and enqueues delivery in the outbox only if an
	 * unverified account exists. Holds a pessimistic lock on the user row only for the
	 * brief local database operations (invalidation + token insert + outbox insert),
	 * never for SMTP I/O. If outbox enqueue fails, the transaction rolls back cleanly.
	 * Returns silently for unknown and already-verified accounts so callers always return
	 * a uniform 202 response without leaking account existence.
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
		if (requiresNewTx != null) {
			requiresNewTx.executeWithoutResult(status -> {
				AuthUser locked = authUserRepository.findByIdForUpdate(user.getId()).orElse(null);
				if (locked == null || locked.isEmailVerified()) {
					return;
				}
				issueAndEnqueueInternal(locked);
			});
		} else {
			issueAndEnqueueInternal(user);
		}
	}

	private void issueAndEnqueueInternal(AuthUser user) {
		Instant now = clock.instant();
		tokenRepository.invalidateActiveTokensForUser(user.getId(), now);

		String rawToken = generateOpaqueToken();
		String tokenHash = sha256Hex(rawToken);
		Instant expiresAt = now.plus(properties.getTokenExpiration());

		EmailVerificationToken entity = new EmailVerificationToken(user, tokenHash, expiresAt, now);
		tokenRepository.saveAndFlush(entity);

		String verificationUrl = buildVerificationUrl(rawToken);
		outboxService.enqueueVerificationEmail(user.getEmail(), verificationUrl, expiresAt);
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
