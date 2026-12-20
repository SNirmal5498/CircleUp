package com.circleup.auth.service;

import com.circleup.auth.config.EmailOutboxProperties;
import com.circleup.auth.config.JwtProperties;
import com.circleup.auth.exception.OutboxPayloadException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Service;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Objects;

/**
 * Encrypts and decrypts transient outbox payloads (verification/reset action URLs)
 * using AES-256-GCM from the JDK crypto provider so raw tokens are never stored
 * in plaintext in {@code auth.email_outbox}.
 *
 * <p><strong>Key management &amp; rotation:</strong> In the {@code prod} profile,
 * a dedicated {@code AUTH_EMAIL_OUTBOX_ENCRYPTION_KEY} (minimum 32 UTF-8 bytes,
 * distinct from {@code JWT_SECRET}) is strictly required. Rotating this key
 * renders any previously encrypted, undelivered {@code PENDING}/{@code PROCESSING}
 * outbox rows undecryptable; drain the outbox before rotating or expect affected
 * users to request a fresh verification/reset email.
 *
 * <p>In non-production profiles, if {@code circleup.email-outbox.encryption-key}
 * is blank, the service derives a domain-separated key from {@code circleup.jwt.secret}
 * for local/test convenience.
 */
@Service
public class EmailOutboxCryptoService {

	public static final int MIN_KEY_BYTES = 32;

	private static final String CIPHER_ALGORITHM = "AES/GCM/NoPadding";
	private static final String KEY_ALGORITHM = "AES";
	private static final String DOMAIN_SEPARATOR = "circleup:email-outbox:v1:";
	private static final int IV_BYTES = 12;
	private static final int TAG_BITS = 128;

	private final SecretKey secretKey;
	private final SecureRandom secureRandom = new SecureRandom();

	@Autowired
	public EmailOutboxCryptoService(
			EmailOutboxProperties outboxProperties,
			JwtProperties jwtProperties,
			Environment environment
	) {
		this(
				outboxProperties,
				jwtProperties,
				environment != null && environment.acceptsProfiles(Profiles.of("prod"))
		);
	}

	public EmailOutboxCryptoService(EmailOutboxProperties outboxProperties, JwtProperties jwtProperties) {
		this(outboxProperties, jwtProperties, false);
	}

	public EmailOutboxCryptoService(
			EmailOutboxProperties outboxProperties,
			JwtProperties jwtProperties,
			boolean prodProfileActive
	) {
		Objects.requireNonNull(outboxProperties, "outboxProperties must not be null");
		Objects.requireNonNull(jwtProperties, "jwtProperties must not be null");

		String dedicatedKey = outboxProperties.getEncryptionKey();
		String jwtSecret = jwtProperties.getSecret();
		String rawMaterial;

		if (prodProfileActive) {
			rawMaterial = validateProductionKey(dedicatedKey, jwtSecret);
		} else if (dedicatedKey != null && !dedicatedKey.isBlank()) {
			rawMaterial = dedicatedKey.trim();
		} else {
			rawMaterial = jwtSecret == null ? null : jwtSecret.trim();
		}

		if (rawMaterial == null || rawMaterial.isBlank()) {
			throw new IllegalStateException("Email outbox encryption key material must not be blank.");
		}
		this.secretKey = deriveKey(rawMaterial);
	}

	/**
	 * Validates that a dedicated production outbox encryption key is present, meets minimum
	 * length, and is distinct from {@code JWT_SECRET} after trimming surrounding whitespace.
	 * Never includes secret values in thrown exception messages.
	 */
	public static String validateProductionKey(String encryptionKey, String jwtSecret) {
		if (encryptionKey == null || encryptionKey.isBlank()) {
			throw new IllegalStateException(
					"AUTH_EMAIL_OUTBOX_ENCRYPTION_KEY must be explicitly configured in the prod profile."
			);
		}
		String normalizedKey = encryptionKey.trim();
		if (normalizedKey.getBytes(StandardCharsets.UTF_8).length < MIN_KEY_BYTES) {
			throw new IllegalStateException(
					"AUTH_EMAIL_OUTBOX_ENCRYPTION_KEY must be at least " + MIN_KEY_BYTES + " bytes in the prod profile."
			);
		}
		String normalizedJwtSecret = jwtSecret == null ? null : jwtSecret.trim();
		if (normalizedJwtSecret != null && !normalizedJwtSecret.isEmpty() && normalizedKey.equals(normalizedJwtSecret)) {
			throw new IllegalStateException(
					"AUTH_EMAIL_OUTBOX_ENCRYPTION_KEY must be distinct from JWT_SECRET in the prod profile."
			);
		}
		return normalizedKey;
	}

	public String encrypt(String plaintext) {
		Objects.requireNonNull(plaintext, "plaintext must not be null");
		try {
			byte[] iv = new byte[IV_BYTES];
			secureRandom.nextBytes(iv);

			Cipher cipher = Cipher.getInstance(CIPHER_ALGORITHM);
			cipher.init(Cipher.ENCRYPT_MODE, secretKey, new GCMParameterSpec(TAG_BITS, iv));
			byte[] ciphertext = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));

			Base64.Encoder encoder = Base64.getEncoder();
			return encoder.encodeToString(iv) + ":" + encoder.encodeToString(ciphertext);
		} catch (GeneralSecurityException ex) {
			throw new IllegalStateException("Failed to encrypt outbox payload.", ex);
		}
	}

	public String decrypt(String encryptedPayload) {
		if (encryptedPayload == null || encryptedPayload.isBlank()) {
			throw new OutboxPayloadException("Outbox payload is missing or already cleared.");
		}
		int separator = encryptedPayload.indexOf(':');
		if (separator <= 0 || separator >= encryptedPayload.length() - 1) {
			throw new OutboxPayloadException("Outbox payload format is invalid.");
		}
		try {
			Base64.Decoder decoder = Base64.getDecoder();
			byte[] iv = decoder.decode(encryptedPayload.substring(0, separator));
			if (iv.length != IV_BYTES) {
				throw new OutboxPayloadException("Outbox payload IV length is invalid.");
			}
			byte[] ciphertext = decoder.decode(encryptedPayload.substring(separator + 1));

			Cipher cipher = Cipher.getInstance(CIPHER_ALGORITHM);
			cipher.init(Cipher.DECRYPT_MODE, secretKey, new GCMParameterSpec(TAG_BITS, iv));
			byte[] plaintext = cipher.doFinal(ciphertext);
			return new String(plaintext, StandardCharsets.UTF_8);
		} catch (OutboxPayloadException ex) {
			throw ex;
		} catch (GeneralSecurityException | IllegalArgumentException ex) {
			throw new OutboxPayloadException("Failed to decrypt outbox payload.", ex);
		}
	}

	private static SecretKey deriveKey(String rawMaterial) {
		try {
			MessageDigest digest = MessageDigest.getInstance("SHA-256");
			byte[] keyBytes = digest.digest((DOMAIN_SEPARATOR + rawMaterial).getBytes(StandardCharsets.UTF_8));
			return new SecretKeySpec(keyBytes, KEY_ALGORITHM);
		} catch (GeneralSecurityException ex) {
			throw new IllegalStateException("SHA-256 algorithm unavailable for outbox key derivation.", ex);
		}
	}
}
