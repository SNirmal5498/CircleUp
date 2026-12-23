package com.circleup.auth.config;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ProductionConfigValidatorTest {

	@Test
	void validProductionConfigurationPassesValidation() {
		ProductionConfigValidator validator = buildValidator(
				List.of("https://app.circleup.example", "https://admin.circleup.example"),
				"https://app.circleup.example/verify-email",
				"https://app.circleup.example/reset-password",
				"true",
				false,
				false
		);

		assertThatCode(validator::validate).doesNotThrowAnyException();
	}

	@Test
	void rejectsMissingOrEmptyAllowedOrigins() {
		ProductionConfigValidator validator = buildValidator(
				List.of(),
				"https://app.circleup.example/verify-email",
				"https://app.circleup.example/reset-password",
				"true",
				false,
				false
		);

		assertThatThrownBy(validator::validate)
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("AUTH_ALLOWED_ORIGINS");
	}

	@Test
	void rejectsLocalhostAllowedOriginsByDefaultInProd() {
		ProductionConfigValidator validator = buildValidator(
				List.of("http://localhost:5173"),
				"https://app.circleup.example/verify-email",
				"https://app.circleup.example/reset-password",
				"true",
				false,
				false
		);

		assertThatThrownBy(validator::validate)
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("localhost");
	}

	@Test
	void allowsLocalhostOriginsOnlyWhenExplicitlyPermitted() {
		ProductionConfigValidator validator = buildValidator(
				List.of("http://localhost:5173"),
				"https://app.circleup.example/verify-email",
				"https://app.circleup.example/reset-password",
				"false",
				true,
				false
		);

		assertThatCode(validator::validate).doesNotThrowAnyException();
	}

	@Test
	void rejectsLocalhostAndHttpVerificationAndResetUrls() {
		ProductionConfigValidator localhostVerify = buildValidator(
				List.of("https://app.circleup.example"),
				"https://localhost:5173/verify-email",
				"https://app.circleup.example/reset-password",
				"true",
				false,
				false
		);
		assertThatThrownBy(localhostVerify::validate)
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("AUTH_EMAIL_VERIFICATION_BASE_URL");

		ProductionConfigValidator httpReset = buildValidator(
				List.of("https://app.circleup.example"),
				"https://app.circleup.example/verify-email",
				"http://app.circleup.example/reset-password",
				"true",
				false,
				false
		);
		assertThatThrownBy(httpReset::validate)
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("AUTH_PASSWORD_RESET_BASE_URL");

		ProductionConfigValidator localhostReset = buildValidator(
				List.of("https://app.circleup.example"),
				"https://app.circleup.example/verify-email",
				"https://127.0.0.1:5173/reset-password",
				"true",
				false,
				false
		);
		assertThatThrownBy(localhostReset::validate)
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("AUTH_PASSWORD_RESET_BASE_URL");
	}

	@Test
	void requiresExplicitRedisTlsSettingInProd() {
		ProductionConfigValidator missingTls = buildValidator(
				List.of("https://app.circleup.example"),
				"https://app.circleup.example/verify-email",
				"https://app.circleup.example/reset-password",
				"",
				false,
				false
		);

		assertThatThrownBy(missingTls::validate)
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("VALKEY_SSL_ENABLED");
	}

	@Test
	void validatesRequiredSmtpSettingsWhenMailEnabledWithoutExposingSecrets() {
		MailProperties badMail = new MailProperties();
		badMail.setEnabled(true);
		badMail.setHost("");
		badMail.setFrom("no-reply@circleup.example");
		badMail.setPassword("super-secret-smtp-password");

		MockEnvironment env = new MockEnvironment().withProperty("spring.data.redis.ssl.enabled", "true");
		RefreshTokenProperties rt = new RefreshTokenProperties();
		rt.setAllowedOrigins(List.of("https://app.circleup.example"));
		EmailVerificationProperties ev = new EmailVerificationProperties();
		ev.setVerificationBaseUrl("https://app.circleup.example/verify-email");
		PasswordResetProperties pr = new PasswordResetProperties();
		pr.setResetBaseUrl("https://app.circleup.example/reset-password");

		ProductionConfigValidator validator = new ProductionConfigValidator(rt, ev, pr, badMail, env, false);

		assertThatThrownBy(validator::validate)
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("MAIL_HOST")
				.hasMessageNotContaining("super-secret-smtp-password");
	}

	@Test
	void rejectsHttpWildcardUserinfoPathQueryFragmentAndLoopbackOriginsInProd() {
		List<String> badOrigins = List.of(
				"http://app.circleup.example",
				"https://*.circleup.example",
				"https://user:pass@app.circleup.example",
				"https://app.circleup.example/api",
				"https://app.circleup.example?foo=bar",
				"https://app.circleup.example#frag",
				"not a uri",
				"https://127.0.0.1:5173",
				"https://127.1.2.3",
				"https://0.0.0.0:8080",
				"https://[::1]:5173",
				"https://[::]:8080"
		);

		for (String badOrigin : badOrigins) {
			ProductionConfigValidator validator = buildValidator(
					List.of(badOrigin),
					"https://app.circleup.example/verify-email",
					"https://app.circleup.example/reset-password",
					"true",
					false,
					false
			);
			assertThatThrownBy(validator::validate)
					.as("Expected rejection for origin: %s", badOrigin)
					.isInstanceOf(IllegalStateException.class)
					.hasMessageContaining("AUTH_ALLOWED_ORIGINS");
		}
	}

	@Test
	void rejectsInvalidRedisTlsValueAndInvalidMailPortOrFrom() {
		ProductionConfigValidator badTls = buildValidator(
				List.of("https://app.circleup.example"),
				"https://app.circleup.example/verify-email",
				"https://app.circleup.example/reset-password",
				"maybe",
				false,
				false
		);
		assertThatThrownBy(badTls::validate)
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("VALKEY_SSL_ENABLED");

		MailProperties badPort = validMailProps();
		badPort.setPort(70000);
		assertThatThrownBy(() -> validatorWithMail(badPort).validate())
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("MAIL_PORT");

		MailProperties zeroPort = validMailProps();
		zeroPort.setPort(0);
		assertThatThrownBy(() -> validatorWithMail(zeroPort).validate())
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("MAIL_PORT");

		MailProperties badFrom = validMailProps();
		badFrom.setFrom("not-an-email");
		assertThatThrownBy(() -> validatorWithMail(badFrom).validate())
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("MAIL_FROM");
	}

	@Test
	void requiresSmtpCredentialsOnlyWhenSmtpAuthEnabled() {
		MailProperties missingUser = validMailProps();
		missingUser.setUsername("");
		assertThatThrownBy(() -> validatorWithMail(missingUser).validate())
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("MAIL_USERNAME")
				.hasMessageNotContaining("secret-smtp-pass");

		MailProperties missingPass = validMailProps();
		missingPass.setPassword("");
		assertThatThrownBy(() -> validatorWithMail(missingPass).validate())
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("MAIL_PASSWORD");

		// Valid with auth=true and credentials
		assertThatCode(() -> validatorWithMail(validMailProps()).validate())
				.doesNotThrowAnyException();

		// Valid with auth=false and no credentials
		MailProperties noAuth = validMailProps();
		noAuth.setSmtpAuth(false);
		noAuth.setUsername("");
		noAuth.setPassword("");
		assertThatCode(() -> validatorWithMail(noAuth).validate())
				.doesNotThrowAnyException();
	}

	@Test
	void rejectsUnsafeWildcardUserinfoFragmentMalformedAndMappedLoopbackBaseUrls() {
		List<String> badBaseUrls = List.of(
				"https://*.circleup.example/verify-email",
				"https://user:pass@app.circleup.example/verify-email",
				"https://app.circleup.example/verify-email#section",
				"not a url",
				"http://app.circleup.example/verify-email",
				"https://localhost./verify-email",
				"https://[::ffff:127.0.0.1]/verify-email",
				"https://[::ffff:0.0.0.0]/verify-email"
		);

		for (String badUrl : badBaseUrls) {
			ProductionConfigValidator verifyValidator = buildValidator(
					List.of("https://app.circleup.example"),
					badUrl,
					"https://app.circleup.example/reset-password",
					"true",
					false,
					false
			);
			assertThatThrownBy(verifyValidator::validate)
					.as("Expected rejection for verification base URL: %s", badUrl)
					.isInstanceOf(IllegalStateException.class)
					.hasMessageContaining("AUTH_EMAIL_VERIFICATION_BASE_URL");

			ProductionConfigValidator resetValidator = buildValidator(
					List.of("https://app.circleup.example"),
					"https://app.circleup.example/verify-email",
					badUrl,
					"true",
					false,
					false
			);
			assertThatThrownBy(resetValidator::validate)
					.as("Expected rejection for reset base URL: %s", badUrl)
					.isInstanceOf(IllegalStateException.class)
					.hasMessageContaining("AUTH_PASSWORD_RESET_BASE_URL");
		}
	}

	private static MailProperties validMailProps() {
		MailProperties mail = new MailProperties();
		mail.setEnabled(true);
		mail.setHost("smtp.circleup.example");
		mail.setPort(587);
		mail.setFrom("no-reply@circleup.example");
		mail.setSmtpAuth(true);
		mail.setUsername("smtp-user");
		mail.setPassword("secret-smtp-pass");
		return mail;
	}

	private static ProductionConfigValidator validatorWithMail(MailProperties mail) {
		RefreshTokenProperties rt = new RefreshTokenProperties();
		rt.setAllowedOrigins(List.of("https://app.circleup.example"));
		EmailVerificationProperties ev = new EmailVerificationProperties();
		ev.setVerificationBaseUrl("https://app.circleup.example/verify-email");
		PasswordResetProperties pr = new PasswordResetProperties();
		pr.setResetBaseUrl("https://app.circleup.example/reset-password");
		MockEnvironment env = new MockEnvironment().withProperty("spring.data.redis.ssl.enabled", "true");
		return new ProductionConfigValidator(rt, ev, pr, mail, env, false);
	}

	private static ProductionConfigValidator buildValidator(
			List<String> origins,
			String verifyUrl,
			String resetUrl,
			String redisTls,
			boolean allowLocalhostOrigins,
			boolean mailEnabled
	) {
		RefreshTokenProperties rt = new RefreshTokenProperties();
		rt.setAllowedOrigins(origins);

		EmailVerificationProperties ev = new EmailVerificationProperties();
		ev.setVerificationBaseUrl(verifyUrl);

		PasswordResetProperties pr = new PasswordResetProperties();
		pr.setResetBaseUrl(resetUrl);

		MailProperties mail = new MailProperties();
		mail.setEnabled(mailEnabled);
		if (mailEnabled) {
			mail.setHost("smtp.circleup.example");
			mail.setPort(587);
			mail.setFrom("no-reply@circleup.example");
		}

		MockEnvironment env = new MockEnvironment();
		if (redisTls != null) {
			env.setProperty("spring.data.redis.ssl.enabled", redisTls);
		}

		return new ProductionConfigValidator(rt, ev, pr, mail, env, allowLocalhostOrigins);
	}

	@Test
	void validatesDedicatedOutboxEncryptionKeyInProdWithoutLeakingSecrets() {
		String jwtSecret = "jwt-signing-secret-that-is-at-least-32-bytes-long";
		String strongOutboxKey = "dedicated-outbox-encryption-key-at-least-32-bytes";

		// Missing key -> rejected
		assertThatThrownBy(() -> validatorWithOutboxKey("", jwtSecret).validate())
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("AUTH_EMAIL_OUTBOX_ENCRYPTION_KEY");

		// Short key -> rejected without leaking key value
		String shortKey = "too-short-secret";
		assertThatThrownBy(() -> validatorWithOutboxKey(shortKey, jwtSecret).validate())
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("AUTH_EMAIL_OUTBOX_ENCRYPTION_KEY")
				.hasMessageNotContaining(shortKey);

		// Reusing JWT_SECRET -> rejected without leaking secret
		assertThatThrownBy(() -> validatorWithOutboxKey(jwtSecret, jwtSecret).validate())
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("distinct from JWT_SECRET")
				.hasMessageNotContaining(jwtSecret);

		// Reusing JWT_SECRET with surrounding whitespace -> rejected without leaking secret
		assertThatThrownBy(() -> validatorWithOutboxKey("  " + jwtSecret + "\n", jwtSecret).validate())
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("distinct from JWT_SECRET")
				.hasMessageNotContaining(jwtSecret);

		// Valid dedicated key -> passes
		assertThatCode(() -> validatorWithOutboxKey(strongOutboxKey, jwtSecret).validate())
				.doesNotThrowAnyException();
	}

	private static ProductionConfigValidator validatorWithOutboxKey(String outboxKey, String jwtSecret) {
		RefreshTokenProperties rt = new RefreshTokenProperties();
		rt.setAllowedOrigins(List.of("https://app.circleup.example"));
		EmailVerificationProperties ev = new EmailVerificationProperties();
		ev.setVerificationBaseUrl("https://app.circleup.example/verify-email");
		PasswordResetProperties pr = new PasswordResetProperties();
		pr.setResetBaseUrl("https://app.circleup.example/reset-password");
		MailProperties mail = new MailProperties();
		mail.setEnabled(false);
		EmailOutboxProperties outbox = new EmailOutboxProperties();
		outbox.setEncryptionKey(outboxKey);
		JwtProperties jwt = new JwtProperties();
		jwt.setSecret(jwtSecret);
		MockEnvironment env = new MockEnvironment().withProperty("spring.data.redis.ssl.enabled", "true");
		return new ProductionConfigValidator(rt, ev, pr, mail, outbox, jwt, env, false);
	}
}
