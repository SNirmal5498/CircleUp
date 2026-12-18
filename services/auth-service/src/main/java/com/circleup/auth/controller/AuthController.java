package com.circleup.auth.controller;

import com.circleup.auth.config.OpenApiConfig;
import com.circleup.auth.dto.ApiErrorResponse;
import com.circleup.auth.dto.AuthResponse;
import com.circleup.auth.dto.CurrentUserResponse;
import com.circleup.auth.dto.LoginRequest;
import com.circleup.auth.dto.RegisterRequest;
import com.circleup.auth.exception.InvalidCredentialsException;
import com.circleup.auth.security.ClientIpResolver;
import com.circleup.auth.service.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * REST endpoints for user registration, login, and authenticated caller identity.
 */
@RestController
@RequestMapping("/api/auth")
@Tag(name = "Authentication", description = "Registration, login, and authenticated caller identity")
public class AuthController {

	private final AuthService authService;
	private final ClientIpResolver clientIpResolver;

	public AuthController(AuthService authService, ClientIpResolver clientIpResolver) {
		this.authService = authService;
		this.clientIpResolver = clientIpResolver;
	}

	@PostMapping("/register")
	@Operation(
			summary = "Register a new CircleUp account",
			description = "Creates a new member account with BCrypt-hashed credentials and returns a Bearer JWT access token."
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
					description = "Rate Limiter Unavailable",
					content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))
			)
	})
	public ResponseEntity<AuthResponse> register(@Valid @RequestBody RegisterRequest request) {
		AuthResponse response = authService.register(request);
		return ResponseEntity.status(HttpStatus.CREATED).body(response);
	}

	@PostMapping("/login")
	@Operation(
			summary = "Authenticate a CircleUp account",
			description = "Validates email and password credentials and returns a Bearer JWT access token."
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
					description = "Rate Limiter Unavailable",
					content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))
			)
	})
	public ResponseEntity<AuthResponse> login(
			@Valid @RequestBody LoginRequest request,
			HttpServletRequest httpRequest
	) {
		return ResponseEntity.ok(authService.login(request, clientIpResolver.resolve(httpRequest)));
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
