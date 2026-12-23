package com.circleup.auth.config;

import com.circleup.auth.service.EmailOutboxCryptoService;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Fails fast on startup when the production profile is missing required settings
 * or accidentally uses unsafe localhost defaults.
 * Never includes credentials or secrets in error messages.
 */
@Component
@Profile("prod")
public class ProductionConfigValidator {

	private static final Pattern EMAIL_PATTERN = Pattern.compile("^[^\\s@<>]+@[^\\s@<>]+\\.[^\\s@<>]+$");
	private static final Pattern IPV4_LOOPBACK_PATTERN = Pattern.compile("^127\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}$");

	private final RefreshTokenProperties refreshTokenProperties;
	private final EmailVerificationProperties emailVerificationProperties;
	private final PasswordResetProperties passwordResetProperties;
	private final MailProperties mailProperties;
	private final EmailOutboxProperties emailOutboxProperties;
	private final JwtProperties jwtProperties;
	private final Environment environment;
	private final boolean allowLocalhostOrigins;

	@Autowired
	public ProductionConfigValidator(
			RefreshTokenProperties refreshTokenProperties,
			EmailVerificationProperties emailVerificationProperties,
			PasswordResetProperties passwordResetProperties,
			MailProperties mailProperties,
			EmailOutboxProperties emailOutboxProperties,
			JwtProperties jwtProperties,
			Environment environment,
			@Value("${circleup.production.allow-localhost-origins:false}") boolean allowLocalhostOrigins
	) {
		this.refreshTokenProperties = refreshTokenProperties;
		this.emailVerificationProperties = emailVerificationProperties;
		this.passwordResetProperties = passwordResetProperties;
		this.mailProperties = mailProperties;
		this.emailOutboxProperties = emailOutboxProperties;
		this.jwtProperties = jwtProperties;
		this.environment = environment;
		this.allowLocalhostOrigins = allowLocalhostOrigins;
	}

	public ProductionConfigValidator(
			RefreshTokenProperties refreshTokenProperties,
			EmailVerificationProperties emailVerificationProperties,
			PasswordResetProperties passwordResetProperties,
			MailProperties mailProperties,
			Environment environment,
			boolean allowLocalhostOrigins
	) {
		this(
				refreshTokenProperties,
				emailVerificationProperties,
				passwordResetProperties,
				mailProperties,
				null,
				null,
				environment,
				allowLocalhostOrigins
		);
	}

	@PostConstruct
	public void validate() {
		validateAllowedOrigins(refreshTokenProperties.getAllowedOrigins(), allowLocalhostOrigins);

		if (emailVerificationProperties.isEnabled()) {
			validateBaseUrl(
					"AUTH_EMAIL_VERIFICATION_BASE_URL",
					emailVerificationProperties.getVerificationBaseUrl()
			);
		}

		if (passwordResetProperties.isEnabled()) {
			validateBaseUrl(
					"AUTH_PASSWORD_RESET_BASE_URL",
					passwordResetProperties.getResetBaseUrl()
			);
		}

		validateRedisTlsExplicit();
		validateEmailOutboxEncryptionKey();

		if (mailProperties.isEnabled()) {
			validateMailConfig();
		}
	}

	private void validateEmailOutboxEncryptionKey() {
		if (emailOutboxProperties == null) {
			return;
		}
		EmailOutboxCryptoService.validateProductionKey(
				emailOutboxProperties.getEncryptionKey(),
				jwtProperties != null ? jwtProperties.getSecret() : null
		);
	}

	private void validateAllowedOrigins(List<String> origins, boolean allowLocalhost) {
		List<String> nonBlank = origins == null
				? List.of()
				: origins.stream().filter(o -> o != null && !o.isBlank()).map(String::trim).toList();

		if (nonBlank.isEmpty()) {
			throw new IllegalStateException(
					"AUTH_ALLOWED_ORIGINS must be explicitly configured in the prod profile."
			);
		}

		for (String origin : nonBlank) {
			if (origin.contains("*")) {
				throw new IllegalStateException(
						"AUTH_ALLOWED_ORIGINS must not contain wildcard origins in the prod profile."
				);
			}
			URI uri = parseUri("AUTH_ALLOWED_ORIGINS", origin);
			if (uri.getRawUserInfo() != null) {
				throw new IllegalStateException(
						"AUTH_ALLOWED_ORIGINS must not contain embedded userinfo credentials."
				);
			}
			String rawPath = uri.getRawPath();
			if (rawPath != null && !rawPath.isEmpty() && !"/".equals(rawPath)) {
				throw new IllegalStateException(
						"AUTH_ALLOWED_ORIGINS entries must not contain a path component."
				);
			}
			if (uri.getRawQuery() != null || uri.getRawFragment() != null) {
				throw new IllegalStateException(
						"AUTH_ALLOWED_ORIGINS entries must not contain query or fragment components."
				);
			}
			String scheme = uri.getScheme().toLowerCase(Locale.ROOT);
			String host = uri.getHost();
			boolean localhost = isLocalhost(host);
			if (!allowLocalhost && localhost) {
				throw new IllegalStateException(
						"AUTH_ALLOWED_ORIGINS must not contain localhost or loopback addresses in the prod profile."
				);
			}
			if (!"https".equals(scheme) && !(allowLocalhost && localhost && "http".equals(scheme))) {
				throw new IllegalStateException(
						"AUTH_ALLOWED_ORIGINS must use HTTPS in the prod profile."
				);
			}
		}
	}

	private void validateBaseUrl(String envVarName, String rawUrl) {
		if (rawUrl == null || rawUrl.isBlank()) {
			throw new IllegalStateException(
					envVarName + " must be explicitly configured in the prod profile."
			);
		}
		String trimmed = rawUrl.trim();
		if (trimmed.contains("*")) {
			throw new IllegalStateException(
					envVarName + " must not contain wildcard characters in the prod profile."
			);
		}
		URI uri = parseUri(envVarName, trimmed);
		if (uri.getRawUserInfo() != null) {
			throw new IllegalStateException(
					envVarName + " must not contain embedded userinfo credentials."
			);
		}
		if (uri.getRawFragment() != null) {
			throw new IllegalStateException(
					envVarName + " must not contain a URL fragment."
			);
		}
		String scheme = uri.getScheme() != null ? uri.getScheme().toLowerCase(Locale.ROOT) : "";
		if (!"https".equals(scheme)) {
			throw new IllegalStateException(
					envVarName + " must use HTTPS in the prod profile."
			);
		}
		if (isLocalhost(uri.getHost())) {
			throw new IllegalStateException(
					envVarName + " must not point to localhost or loopback addresses in the prod profile."
			);
		}
	}

	private void validateRedisTlsExplicit() {
		String rawTls = environment.getProperty("spring.data.redis.ssl.enabled");
		if (rawTls == null || rawTls.isBlank()) {
			throw new IllegalStateException(
					"VALKEY_SSL_ENABLED must be explicitly set to 'true' or 'false' in the prod profile."
			);
		}
		String normalized = rawTls.trim().toLowerCase(Locale.ROOT);
		if (!"true".equals(normalized) && !"false".equals(normalized)) {
			throw new IllegalStateException(
					"VALKEY_SSL_ENABLED must be either 'true' or 'false' in the prod profile."
			);
		}
	}

	private void validateMailConfig() {
		if (mailProperties.getHost() == null || mailProperties.getHost().isBlank()) {
			throw new IllegalStateException("MAIL_HOST must be set when AUTH_MAIL_ENABLED=true.");
		}
		if (mailProperties.getPort() <= 0 || mailProperties.getPort() > 65535) {
			throw new IllegalStateException("MAIL_PORT must be a valid TCP port (1-65535) when AUTH_MAIL_ENABLED=true.");
		}
		String from = mailProperties.getFrom();
		if (from == null || from.isBlank() || !EMAIL_PATTERN.matcher(from.trim()).matches()) {
			throw new IllegalStateException("MAIL_FROM must be a valid email address when AUTH_MAIL_ENABLED=true.");
		}
		if (mailProperties.isSmtpAuth()) {
			if (mailProperties.getUsername() == null || mailProperties.getUsername().isBlank()) {
				throw new IllegalStateException(
						"MAIL_USERNAME must be set when AUTH_MAIL_ENABLED=true and MAIL_SMTP_AUTH=true."
				);
			}
			if (mailProperties.getPassword() == null || mailProperties.getPassword().isBlank()) {
				throw new IllegalStateException(
						"MAIL_PASSWORD must be set when AUTH_MAIL_ENABLED=true and MAIL_SMTP_AUTH=true."
				);
			}
		}
	}

	private static URI parseUri(String envVarName, String value) {
		try {
			URI uri = new URI(value);
			if (uri.getScheme() == null || uri.getHost() == null || uri.getHost().isBlank()) {
				throw new IllegalStateException(envVarName + " must contain a valid absolute URL.");
			}
			return uri;
		} catch (URISyntaxException ex) {
			throw new IllegalStateException(envVarName + " must contain a valid absolute URL.");
		}
	}

	private static boolean isLocalhost(String host) {
		if (host == null) {
			return false;
		}
		String lower = host.trim().toLowerCase(Locale.ROOT);
		while (lower.endsWith(".")) {
			lower = lower.substring(0, lower.length() - 1);
		}
		String unbracketed = (lower.startsWith("[") && lower.endsWith("]"))
				? lower.substring(1, lower.length() - 1)
				: lower;
		if (unbracketed.startsWith("::ffff:")) {
			unbracketed = unbracketed.substring("::ffff:".length());
		}
		return "localhost".equals(unbracketed)
				|| unbracketed.endsWith(".localhost")
				|| "0.0.0.0".equals(unbracketed)
				|| "::".equals(unbracketed)
				|| "::1".equals(unbracketed)
				|| "0:0:0:0:0:0:0:1".equals(unbracketed)
				|| "0:0:0:0:0:0:0:0".equals(unbracketed)
				|| IPV4_LOOPBACK_PATTERN.matcher(unbracketed).matches();
	}
}
