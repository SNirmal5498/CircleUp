package com.circleup.auth.controller;

import com.circleup.auth.config.OpenApiConfig;
import com.circleup.auth.config.RefreshTokenProperties;
import com.circleup.auth.dto.ApiErrorResponse;
import com.circleup.auth.dto.AuthResponse;
import com.circleup.auth.dto.ChangePasswordRequest;
import com.circleup.auth.dto.ChangePasswordResponse;
import com.circleup.auth.dto.CurrentUserResponse;
import com.circleup.auth.dto.ForgotPasswordRequest;
import com.circleup.auth.dto.LoginRequest;
import com.circleup.auth.dto.MessageResponse;
import com.circleup.auth.dto.RegisterRequest;
import com.circleup.auth.dto.ResendVerificationRequest;
import com.circleup.auth.dto.ResetPasswordRequest;
import com.circleup.auth.dto.VerifyEmailRequest;
import com.circleup.auth.exception.AccountDisabledException;
import com.circleup.auth.exception.InvalidCredentialsException;
import com.circleup.auth.exception.InvalidRefreshTokenException;
import com.circleup.auth.exception.InvalidVerificationTokenException;
import com.circleup.auth.exception.RefreshTokenReuseException;
import com.circleup.auth.model.AuthAuditEventType;
import com.circleup.auth.model.AuthAuditOutcome;
import com.circleup.auth.security.ClientIpResolver;
import com.circleup.auth.security.RefreshTokenCookieSupport;
import com.circleup.auth.security.RefreshTokenStore;
import com.circleup.auth.service.AuthAuditService;
import com.circleup.auth.service.AuthService;
import com.circleup.auth.service.EmailVerificationService;
import com.circleup.auth.service.PasswordResetService;
import com.circleup.auth.service.UserProfileSyncClient;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * REST endpoints for user registration, login, session refresh, logout, and authenticated caller identity.
 */
@RestController
@RequestMapping("/api/auth")
@Tag(name = "Authentication", description = "Registration, login, session refresh, logout, and authenticated caller identity")
public class AuthController {

	private final AuthService authService;
	private final ClientIpResolver clientIpResolver;
	private final RefreshTokenCookieSupport refreshTokenCookieSupport;
	private final RefreshTokenProperties refreshTokenProperties;
	private final EmailVerificationService emailVerificationService;
	private final PasswordResetService passwordResetService;
	private final AuthAuditService auditService;
	private final UserProfileSyncClient userProfileSyncClient;

	public AuthController(
			AuthService authService,
			ClientIpResolver clientIpResolver,
			RefreshTokenCookieSupport refreshTokenCookieSupport,
			RefreshTokenProperties refreshTokenProperties,
			EmailVerificationService emailVerificationService,
			PasswordResetService passwordResetService,
			AuthAuditService auditService,
			UserProfileSyncClient userProfileSyncClient
	) {
		this.authService = authService;
		this.clientIpResolver = clientIpResolver;
		this.refreshTokenCookieSupport = refreshTokenCookieSupport;
		this.refreshTokenProperties = refreshTokenProperties;
		this.emailVerificationService = emailVerificationService;
		this.passwordResetService = passwordResetService;
		this.auditService = auditService;
		this.userProfileSyncClient = userProfileSyncClient;
	}

	@PostMapping("/register")
	@Operation(
			summary = "Register a new CircleUp account",
			description = "Creates a new member account with BCrypt-hashed credentials, returns a Bearer JWT access token, and sets an HttpOnly refresh token cookie."
	)
	@ApiResponses({
			@ApiResponse(
					responseCode = "201",
					description = "Account registered successfully",
					content = @Content(schema = @Schema(implementation = AuthResponse.class))
			),
			@ApiResponse(
					responseCode = "400",
					description = "Validation Error",
					content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))
			),
			@ApiResponse(
					responseCode = "409",
					description = "Duplicate Email",
					content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))
			),
			@ApiResponse(
					responseCode = "429",
					description = "Too Many Requests",
					content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))
			),
			@ApiResponse(
					responseCode = "503",
					description = "Rate Limiter or Session Service Unavailable",
					content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))
			)
	})
	public ResponseEntity<AuthResponse> register(
			@Valid @RequestBody RegisterRequest request,
			HttpServletRequest httpRequest
	) {
		AuthResponse response = authService.register(request);
		ResponseEntity.BodyBuilder builder = ResponseEntity.status(HttpStatus.CREATED);
		if (refreshTokenProperties.isEnabled() && response.user() != null) {
			RefreshTokenStore.IssuedRefreshToken issued = authService.issueRefreshToken(response.user().id());
			if (issued != null) {
				ResponseCookie cookie = refreshTokenCookieSupport.buildRefreshCookie(issued.rawToken(), issued.maxAge());
				builder.header(HttpHeaders.SET_COOKIE, cookie.toString());
			}
		}
		auditService.record(
				AuthAuditEventType.USER_REGISTERED,
				AuthAuditOutcome.SUCCESS,
				response.user() != null ? response.user().id() : null,
				httpRequest
		);
		if (response.user() != null && response.user().id() != null && response.accessToken() != null) {
			userProfileSyncClient.syncAfterRegistration(
					response.user().id(),
					response.user().email(),
					request.fullName(),
					response.accessToken()
			);
		}
		return builder.body(response);
	}

	@PostMapping("/login")
	@Operation(
			summary = "Authenticate a CircleUp account",
			description = "Validates email and password credentials, returns a Bearer JWT access token, and sets an HttpOnly refresh token cookie."
	)
	@ApiResponses({
			@ApiResponse(
					responseCode = "200",
					description = "Authenticated successfully",
					content = @Content(schema = @Schema(implementation = AuthResponse.class))
			),
			@ApiResponse(
					responseCode = "400",
					description = "Validation Error",
					content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))
			),
			@ApiResponse(
					responseCode = "401",
					description = "Invalid Credentials",
					content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))
			),
			@ApiResponse(
					responseCode = "403",
					description = "Account Disabled",
					content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))
			),
			@ApiResponse(
					responseCode = "429",
					description = "Too Many Requests",
					content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))
			),
			@ApiResponse(
					responseCode = "503",
					description = "Rate Limiter or Session Service Unavailable",
					content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))
			)
	})
	public ResponseEntity<AuthResponse> login(
			@Valid @RequestBody LoginRequest request,
			HttpServletRequest httpRequest
	) {
		AuthResponse response;
		try {
			response = authService.login(request, clientIpResolver.resolve(httpRequest));
		} catch (AccountDisabledException ex) {
			auditService.record(AuthAuditEventType.ACCOUNT_DISABLED_LOGIN_ATTEMPT, AuthAuditOutcome.FAILURE, null, httpRequest);
			throw ex;
		} catch (InvalidCredentialsException ex) {
			auditService.record(AuthAuditEventType.LOGIN_FAILURE, AuthAuditOutcome.FAILURE, null, httpRequest);
			throw ex;
		}

		ResponseEntity.BodyBuilder builder = ResponseEntity.ok();
		if (refreshTokenProperties.isEnabled() && response.user() != null) {
			RefreshTokenStore.IssuedRefreshToken issued = authService.issueRefreshToken(response.user().id());
			if (issued != null) {
				ResponseCookie cookie = refreshTokenCookieSupport.buildRefreshCookie(issued.rawToken(), issued.maxAge());
				builder.header(HttpHeaders.SET_COOKIE, cookie.toString());
			}
		}
		auditService.record(
				AuthAuditEventType.LOGIN_SUCCESS,
				AuthAuditOutcome.SUCCESS,
				response.user() != null ? response.user().id() : null,
				httpRequest
		);
		return builder.body(response);
	}

	@PostMapping("/refresh")
	@Operation(
			summary = "Rotate refresh token and issue a new access token",
			description = "Validates and rotates the HttpOnly refresh token cookie, reloads current user status and role, and returns a fresh Bearer JWT access token."
	)
	@ApiResponses({
			@ApiResponse(
					responseCode = "200",
					description = "Session refreshed successfully",
					content = @Content(schema = @Schema(implementation = AuthResponse.class))
			),
			@ApiResponse(
					responseCode = "401",
					description = "Invalid, Expired, or Reused Refresh Token",
					content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))
			),
			@ApiResponse(
					responseCode = "403",
					description = "Account Disabled or Forbidden Origin",
					content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))
			),
			@ApiResponse(
					responseCode = "429",
					description = "Too Many Requests",
					content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))
			),
			@ApiResponse(
					responseCode = "503",
					description = "Session Service Unavailable",
					content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))
			)
	})
	public ResponseEntity<AuthResponse> refresh(
			HttpServletRequest httpRequest,
			HttpServletResponse httpResponse
	) {
		refreshTokenCookieSupport.assertAllowedOrigin(httpRequest);
		if (!refreshTokenProperties.isEnabled()) {
			httpResponse.addHeader(HttpHeaders.SET_COOKIE, refreshTokenCookieSupport.buildClearCookie().toString());
			throw new InvalidRefreshTokenException("Refresh token is invalid or expired.");
		}

		Optional<String> rawToken = refreshTokenCookieSupport.extractRefreshToken(httpRequest);
		if (rawToken.isEmpty()) {
			httpResponse.addHeader(HttpHeaders.SET_COOKIE, refreshTokenCookieSupport.buildClearCookie().toString());
			throw new InvalidRefreshTokenException("Refresh token is invalid or expired.");
		}

		try {
			AuthService.RefreshedSession refreshed = authService.refresh(rawToken.get());
			ResponseCookie nextCookie = refreshTokenCookieSupport.buildRefreshCookie(
					refreshed.nextRefreshToken(),
					refreshed.refreshMaxAge()
			);
			auditService.record(
					AuthAuditEventType.REFRESH_TOKEN_SUCCESS,
					AuthAuditOutcome.SUCCESS,
					refreshed.authResponse().user() != null ? refreshed.authResponse().user().id() : null,
					httpRequest
			);
			return ResponseEntity.ok()
					.header(HttpHeaders.SET_COOKIE, nextCookie.toString())
					.body(refreshed.authResponse());
		} catch (RefreshTokenReuseException ex) {
			httpResponse.addHeader(HttpHeaders.SET_COOKIE, refreshTokenCookieSupport.buildClearCookie().toString());
			auditService.record(AuthAuditEventType.REFRESH_TOKEN_REUSE_DETECTED, AuthAuditOutcome.FAILURE, null, httpRequest);
			throw ex;
		} catch (InvalidRefreshTokenException | AccountDisabledException ex) {
			httpResponse.addHeader(HttpHeaders.SET_COOKIE, refreshTokenCookieSupport.buildClearCookie().toString());
			throw ex;
		}
	}

	@PostMapping("/logout")
	@Operation(
			summary = "Revoke the current session and clear the refresh token cookie",
			description = "Revokes the refresh token family in Redis (when present) and clears the HttpOnly refresh token cookie."
	)
	@ApiResponses({
			@ApiResponse(responseCode = "204", description = "Logged out successfully"),
			@ApiResponse(
					responseCode = "403",
					description = "Forbidden Origin",
					content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))
			),
			@ApiResponse(
					responseCode = "503",
					description = "Session Service Unavailable",
					content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))
			)
	})
	public ResponseEntity<Void> logout(HttpServletRequest httpRequest) {
		refreshTokenCookieSupport.assertAllowedOrigin(httpRequest);
		if (refreshTokenProperties.isEnabled()) {
			refreshTokenCookieSupport.extractRefreshToken(httpRequest)
					.ifPresent(authService::logout);
		}
		ResponseCookie clearCookie = refreshTokenCookieSupport.buildClearCookie();
		auditService.record(AuthAuditEventType.LOGOUT_SUCCESS, AuthAuditOutcome.SUCCESS, null, httpRequest);
		return ResponseEntity.noContent()
				.header(HttpHeaders.SET_COOKIE, clearCookie.toString())
				.build();
	}

	@PostMapping("/change-password")
	@Operation(
			summary = "Change the authenticated user's password",
			description = "Verifies the current password, updates the BCrypt password hash, revokes all active refresh-token families for the user, and clears the current refresh cookie.",
			security = @SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME)
	)
	@ApiResponses({
			@ApiResponse(
					responseCode = "200",
					description = "Password changed successfully",
					content = @Content(schema = @Schema(implementation = ChangePasswordResponse.class))
			),
			@ApiResponse(
					responseCode = "400",
					description = "Validation Error or Same As Current Password",
					content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))
			),
			@ApiResponse(
					responseCode = "401",
					description = "Unauthorized or Incorrect Current Password",
					content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))
			),
			@ApiResponse(
					responseCode = "403",
					description = "Account Disabled or Forbidden Origin",
					content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))
			),
			@ApiResponse(
					responseCode = "503",
					description = "Session Service Unavailable",
					content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))
			)
	})
	public ResponseEntity<ChangePasswordResponse> changePassword(
			@Valid @RequestBody ChangePasswordRequest request,
			Authentication authentication,
			HttpServletRequest httpRequest
	) {
		refreshTokenCookieSupport.assertAllowedOrigin(httpRequest);
		if (authentication == null || !authentication.isAuthenticated()
				|| authentication.getName() == null || authentication.getName().isBlank()) {
			throw new InvalidCredentialsException("Authentication is required.");
		}

		UUID userId;
		try {
			userId = UUID.fromString(authentication.getName());
		} catch (IllegalArgumentException ex) {
			throw new InvalidCredentialsException("Authentication is required.");
		}

		authService.changePassword(userId, request);
		auditService.record(AuthAuditEventType.PASSWORD_CHANGED, AuthAuditOutcome.SUCCESS, userId, httpRequest);
		ResponseCookie clearCookie = refreshTokenCookieSupport.buildClearCookie();
		return ResponseEntity.ok()
				.header(HttpHeaders.SET_COOKIE, clearCookie.toString())
				.body(new ChangePasswordResponse("Password changed successfully. Please sign in again."));
	}

	@PostMapping("/verify-email")
	@Operation(
			summary = "Verify a user's email address",
			description = "Validates and atomically consumes a single-use email verification token, marking the associated account as verified."
	)
	@ApiResponses({
			@ApiResponse(
					responseCode = "200",
					description = "Email verified successfully",
					content = @Content(schema = @Schema(implementation = MessageResponse.class))
			),
			@ApiResponse(
					responseCode = "400",
					description = "Validation Error or Invalid/Expired/Used Token",
					content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))
			)
	})
	public ResponseEntity<MessageResponse> verifyEmail(
			@Valid @RequestBody VerifyEmailRequest request,
			HttpServletRequest httpRequest
	) {
		try {
			emailVerificationService.verifyEmail(request.token());
			auditService.record(AuthAuditEventType.EMAIL_VERIFICATION_SUCCESS, AuthAuditOutcome.SUCCESS, null, httpRequest);
			return ResponseEntity.ok(new MessageResponse("Email verified successfully."));
		} catch (InvalidVerificationTokenException ex) {
			auditService.record(AuthAuditEventType.EMAIL_VERIFICATION_FAILURE, AuthAuditOutcome.FAILURE, null, httpRequest);
			throw ex;
		}
	}

	@PostMapping("/resend-verification")
	@Operation(
			summary = "Resend email verification link",
			description = "Invalidates any previous unconsumed token and sends a new verification link if an unverified account exists. Always returns a uniform 202 response to prevent user enumeration."
	)
	@ApiResponses({
			@ApiResponse(
					responseCode = "202",
					description = "Request accepted",
					content = @Content(schema = @Schema(implementation = MessageResponse.class))
			),
			@ApiResponse(
					responseCode = "400",
					description = "Validation Error",
					content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))
			),
			@ApiResponse(
					responseCode = "429",
					description = "Too Many Requests",
					content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))
			),
			@ApiResponse(
					responseCode = "503",
					description = "Email Delivery or Rate Limiter Unavailable",
					content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))
			)
	})
	public ResponseEntity<MessageResponse> resendVerification(
			@Valid @RequestBody ResendVerificationRequest request,
			HttpServletRequest httpRequest
	) {
		emailVerificationService.resendVerification(request.email());
		auditService.record(AuthAuditEventType.EMAIL_VERIFICATION_RESENT, AuthAuditOutcome.SUCCESS, null, httpRequest);
		return ResponseEntity.accepted().body(new MessageResponse(
				"If an unverified account exists for this email, a verification link has been sent."
		));
	}

	@PostMapping("/forgot-password")
	@Operation(
			summary = "Request a password reset link",
			description = "Always returns a uniform 202 response regardless of whether an account exists, is disabled, or delivery fails, preventing user enumeration."
	)
	@ApiResponses({
			@ApiResponse(
					responseCode = "202",
					description = "Request accepted",
					content = @Content(schema = @Schema(implementation = MessageResponse.class))
			),
			@ApiResponse(
					responseCode = "400",
					description = "Validation Error",
					content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))
			),
			@ApiResponse(
					responseCode = "429",
					description = "Too Many Requests",
					content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))
			),
			@ApiResponse(
					responseCode = "503",
					description = "Rate Limiter Unavailable",
					content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))
			)
	})
	public ResponseEntity<MessageResponse> forgotPassword(
			@Valid @RequestBody ForgotPasswordRequest request,
			HttpServletRequest httpRequest
	) {
		passwordResetService.requestPasswordReset(request.email());
		auditService.record(AuthAuditEventType.PASSWORD_RESET_REQUESTED, AuthAuditOutcome.SUCCESS, null, httpRequest);
		return ResponseEntity.accepted().body(new MessageResponse(
				"If an eligible account exists for this email, a password reset link has been sent."
		));
	}

	@PostMapping("/reset-password")
	@Operation(
			summary = "Reset password using a single-use recovery token",
			description = "Atomically consumes the reset token, updates the BCrypt password hash without altering email verification status, revokes all active refresh-token families, and clears any refresh cookie."
	)
	@ApiResponses({
			@ApiResponse(
					responseCode = "200",
					description = "Password reset successfully",
					content = @Content(schema = @Schema(implementation = MessageResponse.class))
			),
			@ApiResponse(
					responseCode = "400",
					description = "Validation Error or Invalid/Expired/Used Token",
					content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))
			),
			@ApiResponse(
					responseCode = "503",
					description = "Session Service Unavailable",
					content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))
			)
	})
	public ResponseEntity<MessageResponse> resetPassword(
			@Valid @RequestBody ResetPasswordRequest request,
			HttpServletRequest httpRequest
	) {
		passwordResetService.resetPassword(request.token(), request.newPassword());
		auditService.record(AuthAuditEventType.PASSWORD_RESET_SUCCESS, AuthAuditOutcome.SUCCESS, null, httpRequest);
		ResponseCookie clearCookie = refreshTokenCookieSupport.buildClearCookie();
		return ResponseEntity.ok()
				.header(HttpHeaders.SET_COOKIE, clearCookie.toString())
				.body(new MessageResponse("Password has been reset successfully. Please sign in with your new password."));
	}

	@GetMapping("/me")
	@Operation(
			summary = "Get current authenticated user",
			description = "Returns the authenticated caller's user ID and roles extracted from the verified JWT.",
			security = @SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME)
	)
	@ApiResponses({
			@ApiResponse(
					responseCode = "200",
					description = "Current authenticated user",
					content = @Content(schema = @Schema(implementation = CurrentUserResponse.class))
			),
			@ApiResponse(
					responseCode = "401",
					description = "Unauthorized",
					content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))
			)
	})
	public ResponseEntity<CurrentUserResponse> currentUser(Authentication authentication) {
		if (authentication == null || !authentication.isAuthenticated()
				|| authentication.getName() == null || authentication.getName().isBlank()) {
			throw new InvalidCredentialsException("Authentication is required.");
		}
		List<String> roles = authentication.getAuthorities().stream()
				.map(GrantedAuthority::getAuthority)
				.toList();
		Boolean emailVerified = null;
		try {
			emailVerified = authService.isEmailVerified(UUID.fromString(authentication.getName()));
		} catch (IllegalArgumentException ignored) {
			// Keep emailVerified null when principal name is not a UUID
		}
		return ResponseEntity.ok(new CurrentUserResponse(authentication.getName(), roles, emailVerified));
	}
}
