package com.circleup.auth.service;

import com.circleup.auth.config.AdminBootstrapProperties;
import com.circleup.auth.model.AuthAuditEventType;
import com.circleup.auth.model.AuthAuditOutcome;
import com.circleup.auth.model.AuthUser;
import com.circleup.auth.model.PlatformRole;
import com.circleup.auth.repository.AuthUserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Opt-in, idempotent, concurrency-safe service for provisioning the initial ROLE_ADMIN account.
 * Never promotes existing ROLE_USER accounts, never overwrites existing admin passwords,
 * and never logs credentials or email addresses.
 */
@Service
public class AdminBootstrapService {

	public static final int MIN_ADMIN_PASSWORD_LENGTH = 12;
	public static final int MAX_PASSWORD_UTF8_BYTES = 72;
	public static final int MAX_EMAIL_LENGTH = 255;

	private static final Pattern EMAIL_PATTERN = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");
	private static final Logger log = LoggerFactory.getLogger(AdminBootstrapService.class);

	private final AdminBootstrapProperties properties;
	private final AuthUserRepository authUserRepository;
	private final PasswordEncoder passwordEncoder;
	private final AuthAuditService auditService;

	public AdminBootstrapService(
			AdminBootstrapProperties properties,
			AuthUserRepository authUserRepository,
			PasswordEncoder passwordEncoder
	) {
		this(properties, authUserRepository, passwordEncoder, null);
	}

	@Autowired
	public AdminBootstrapService(
			AdminBootstrapProperties properties,
			AuthUserRepository authUserRepository,
			PasswordEncoder passwordEncoder,
			AuthAuditService auditService
	) {
		this.properties = properties;
		this.authUserRepository = authUserRepository;
		this.passwordEncoder = passwordEncoder;
		this.auditService = auditService;
	}

	/**
	 * Executes initial ROLE_ADMIN provisioning if explicitly enabled.
	 *
	 * @return outcome describing whether an admin was created or skipped safely
	 */
	@Transactional
	public BootstrapOutcome bootstrapIfEnabled() {
		if (!properties.isEnabled()) {
			return BootstrapOutcome.DISABLED;
		}

		String normalizedEmail = validateAndNormalizeEmail(properties.getEmail());
		String password = validatePassword(properties.getPassword());

		Optional<AuthUser> existing = authUserRepository.findByEmailIgnoreCase(normalizedEmail);
		if (existing.isPresent()) {
			if (existing.get().getRole() == PlatformRole.ROLE_ADMIN) {
				log.info("Admin bootstrap skipped: configured administrator account already exists.");
				return BootstrapOutcome.ALREADY_EXISTS;
			}
			log.warn("Admin bootstrap refused: configured email already belongs to a non-admin account.");
			return BootstrapOutcome.CONFLICT_NON_ADMIN;
		}

		String passwordHash = passwordEncoder.encode(password);
		AuthUser adminUser = new AuthUser(normalizedEmail, passwordHash, PlatformRole.ROLE_ADMIN);
		try {
			AuthUser savedAdmin = authUserRepository.saveAndFlush(adminUser);
			log.info("Admin bootstrap completed: initial ROLE_ADMIN account provisioned.");
			if (auditService != null) {
				auditService.record(
						AuthAuditEventType.ADMIN_BOOTSTRAP_COMPLETED,
						AuthAuditOutcome.SUCCESS,
						savedAdmin.getId(),
						null,
						Map.of("role", PlatformRole.ROLE_ADMIN.name())
				);
			}
			return BootstrapOutcome.CREATED;
		} catch (DataIntegrityViolationException ex) {
			log.info("Admin bootstrap skipped: account was provisioned concurrently by another instance.");
			return BootstrapOutcome.ALREADY_EXISTS;
		}
	}

	private static String validateAndNormalizeEmail(String rawEmail) {
		if (rawEmail == null || rawEmail.isBlank()) {
			throw new IllegalStateException(
					"AUTH_BOOTSTRAP_ADMIN_EMAIL must be set when AUTH_BOOTSTRAP_ADMIN_ENABLED=true."
			);
		}
		String normalized = rawEmail.trim().toLowerCase(Locale.ROOT);
		if (normalized.length() > MAX_EMAIL_LENGTH || !EMAIL_PATTERN.matcher(normalized).matches()) {
			throw new IllegalStateException(
					"AUTH_BOOTSTRAP_ADMIN_EMAIL must be a valid email address."
			);
		}
		return normalized;
	}

	private static String validatePassword(String rawPassword) {
		if (rawPassword == null || rawPassword.isBlank()) {
			throw new IllegalStateException(
					"AUTH_BOOTSTRAP_ADMIN_PASSWORD must be set when AUTH_BOOTSTRAP_ADMIN_ENABLED=true."
			);
		}
		if (rawPassword.length() < MIN_ADMIN_PASSWORD_LENGTH) {
			throw new IllegalStateException(
					"AUTH_BOOTSTRAP_ADMIN_PASSWORD must be at least " + MIN_ADMIN_PASSWORD_LENGTH + " characters."
			);
		}
		if (rawPassword.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_UTF8_BYTES) {
			throw new IllegalStateException(
					"AUTH_BOOTSTRAP_ADMIN_PASSWORD must not exceed " + MAX_PASSWORD_UTF8_BYTES + " UTF-8 bytes."
			);
		}
		return rawPassword;
	}

	public enum BootstrapOutcome {
		DISABLED,
		CREATED,
		ALREADY_EXISTS,
		CONFLICT_NON_ADMIN
	}
}
