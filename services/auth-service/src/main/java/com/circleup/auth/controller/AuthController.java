package com.circleup.auth.controller;

import com.circleup.auth.config.OpenApiConfig;
import com.circleup.auth.config.RefreshTokenProperties;
import com.circleup.auth.dto.ApiErrorResponse;
import com.circleup.auth.dto.AuthResponse;
import com.circleup.auth.dto.CurrentUserResponse;
import com.circleup.auth.dto.LoginRequest;
import com.circleup.auth.dto.RegisterRequest;
import com.circleup.auth.exception.AccountDisabledException;
import com.circleup.auth.exception.InvalidCredentialsException;
import com.circleup.auth.exception.InvalidRefreshTokenException;
import com.circleup.auth.security.ClientIpResolver;
import com.circleup.auth.security.RefreshTokenCookieSupport;
import com.circleup.auth.security.RefreshTokenStore;
import com.circleup.auth.service.AuthService;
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

	public AuthController(
			AuthService authService,
			ClientIpResolver clientIpResolver,
			RefreshTokenCookieSupport refreshTokenCookieSupport,
			RefreshTokenProperties refreshTokenProperties
	) {
		this.authService = authService;
		this.clientIpResolver = clientIpResolver;
		this.refreshTokenCookieSupport = refreshTokenCookieSupport;
		this.refreshTokenProperties = refreshTokenProperties;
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
	public ResponseEntity<AuthResponse> register(@Valid @RequestBody RegisterRequest request) {
		AuthResponse response = authService.register(request);
		ResponseEntity.BodyBuilder builder = ResponseEntity.status(HttpStatus.CREATED);
		if (refreshTokenProperties.isEnabled() && response.user() != null) {
			RefreshTokenStore.IssuedRefreshToken issued = authService.issueRefreshToken(response.user().id());
			if (issued != null) {
				ResponseCookie cookie = refreshTokenCookieSupport.buildRefreshCookie(issued.rawToken(), issued.maxAge());
				builder.header(HttpHeaders.SET_COOKIE, cookie.toString());
			}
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
		AuthResponse response = authService.login(request, clientIpResolver.resolve(httpRequest));
		ResponseEntity.BodyBuilder builder = ResponseEntity.ok();
		if (refreshTokenProperties.isEnabled() && response.user() != null) {
			RefreshTokenStore.IssuedRefreshToken issued = authService.issueRefreshToken(response.user().id());
			if (issued != null) {
				ResponseCookie cookie = refreshTokenCookieSupport.buildRefreshCookie(issued.rawToken(), issued.maxAge());
				builder.header(HttpHeaders.SET_COOKIE, cookie.toString());
			}
		}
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
			return ResponseEntity.ok()
					.header(HttpHeaders.SET_COOKIE, nextCookie.toString())
					.body(refreshed.authResponse());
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
		return ResponseEntity.noContent()
				.header(HttpHeaders.SET_COOKIE, clearCookie.toString())
				.build();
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
		return ResponseEntity.ok(new CurrentUserResponse(authentication.getName(), roles));
	}
}
