package com.circleup.auth.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

/**
 * Externalized rate-limiting and login brute-force protection configuration properties.
 */
@Validated
@ConfigurationProperties(prefix = "circleup.rate-limit")
public class RateLimitProperties {

	private boolean enabled = true;

	private boolean trustForwardedHeaders = false;

	@NotNull
	private FailurePolicy failurePolicy = FailurePolicy.FAIL_CLOSED;

	private String keyPrefix = "circleup:auth";

	@Valid
	@NotNull
	private EndpointLimit login = new EndpointLimit(20, Duration.ofMinutes(1));

	@Valid
	@NotNull
	private EndpointLimit register = new EndpointLimit(5, Duration.ofMinutes(5));

	@Valid
	@NotNull
	private EndpointLimit refresh = new EndpointLimit(30, Duration.ofMinutes(1));

	@Valid
	@NotNull
	private EndpointLimit resendVerification = new EndpointLimit(3, Duration.ofMinutes(5));

	@Valid
	@NotNull
	private EndpointLimit forgotPassword = new EndpointLimit(3, Duration.ofMinutes(15));

	@Valid
	@NotNull
	private EndpointLimit verifyEmail = new EndpointLimit(10, Duration.ofMinutes(5));

	@Valid
	@NotNull
	private EndpointLimit resetPassword = new EndpointLimit(5, Duration.ofMinutes(15));

	@Valid
	@NotNull
	private EndpointLimit changePassword = new EndpointLimit(10, Duration.ofMinutes(5));

	@Valid
	@NotNull
	private EndpointLimit admin = new EndpointLimit(60, Duration.ofMinutes(1));

	@Valid
	@NotNull
	private BruteForceConfig bruteForce = new BruteForceConfig();

	public boolean isEnabled() {
		return enabled;
	}

	public void setEnabled(boolean enabled) {
		this.enabled = enabled;
	}

	public boolean isTrustForwardedHeaders() {
		return trustForwardedHeaders;
	}

	public void setTrustForwardedHeaders(boolean trustForwardedHeaders) {
		this.trustForwardedHeaders = trustForwardedHeaders;
	}

	public FailurePolicy getFailurePolicy() {
		return failurePolicy;
	}

	public void setFailurePolicy(FailurePolicy failurePolicy) {
		this.failurePolicy = failurePolicy;
	}

	public String getKeyPrefix() {
		return keyPrefix;
	}

	public void setKeyPrefix(String keyPrefix) {
		this.keyPrefix = keyPrefix;
	}

	public enum FailurePolicy {
		FAIL_CLOSED,
		FAIL_OPEN
	}

	public EndpointLimit getLogin() {
		return login;
	}

	public void setLogin(EndpointLimit login) {
		this.login = login;
	}

	public EndpointLimit getRegister() {
		return register;
	}

	public void setRegister(EndpointLimit register) {
		this.register = register;
	}

	public EndpointLimit getRefresh() {
		return refresh;
	}

	public void setRefresh(EndpointLimit refresh) {
		this.refresh = refresh;
	}

	public EndpointLimit getResendVerification() {
		return resendVerification;
	}

	public void setResendVerification(EndpointLimit resendVerification) {
		this.resendVerification = resendVerification;
	}

	public EndpointLimit getForgotPassword() {
		return forgotPassword;
	}

	public void setForgotPassword(EndpointLimit forgotPassword) {
		this.forgotPassword = forgotPassword;
	}

	public EndpointLimit getVerifyEmail() {
		return verifyEmail;
	}

	public void setVerifyEmail(EndpointLimit verifyEmail) {
		this.verifyEmail = verifyEmail;
	}

	public EndpointLimit getResetPassword() {
		return resetPassword;
	}

	public void setResetPassword(EndpointLimit resetPassword) {
		this.resetPassword = resetPassword;
	}

	public EndpointLimit getChangePassword() {
		return changePassword;
	}

	public void setChangePassword(EndpointLimit changePassword) {
		this.changePassword = changePassword;
	}

	public EndpointLimit getAdmin() {
		return admin;
	}

	public void setAdmin(EndpointLimit admin) {
		this.admin = admin;
	}

	public BruteForceConfig getBruteForce() {
		return bruteForce;
	}

	public void setBruteForce(BruteForceConfig bruteForce) {
		this.bruteForce = bruteForce;
	}

	public static class EndpointLimit {

		@Min(1)
		private int maxRequests;

		@NotNull
		private Duration window;

		public EndpointLimit() {
		}

		public EndpointLimit(int maxRequests, Duration window) {
			this.maxRequests = maxRequests;
			this.window = window;
		}

		public int getMaxRequests() {
			return maxRequests;
		}

		public void setMaxRequests(int maxRequests) {
			this.maxRequests = maxRequests;
		}

		public Duration getWindow() {
			return window;
		}

		public void setWindow(Duration window) {
			this.window = window;
		}
	}

	public static class BruteForceConfig {

		@Min(1)
		private int maxFailedAttempts = 5;

		@NotNull
		private Duration failureWindow = Duration.ofMinutes(5);

		@NotNull
		private Duration cooldown = Duration.ofMinutes(5);

		public int getMaxFailedAttempts() {
			return maxFailedAttempts;
		}

		public void setMaxFailedAttempts(int maxFailedAttempts) {
			this.maxFailedAttempts = maxFailedAttempts;
		}

		public Duration getFailureWindow() {
			return failureWindow;
		}

		public void setFailureWindow(Duration failureWindow) {
			this.failureWindow = failureWindow;
		}

		public Duration getCooldown() {
			return cooldown;
		}

		public void setCooldown(Duration cooldown) {
			this.cooldown = cooldown;
		}
	}
}
