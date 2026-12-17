package com.circleup.auth.service;

import com.circleup.auth.config.JwtProperties;
import com.circleup.auth.dto.AuthResponse;
import com.circleup.auth.dto.LoginRequest;
import com.circleup.auth.dto.RegisterRequest;
import com.circleup.auth.exception.AccountDisabledException;
import com.circleup.auth.exception.DuplicateEmailException;
import com.circleup.auth.exception.InvalidCredentialsException;
import com.circleup.auth.model.AuthUser;
import com.circleup.auth.model.PlatformRole;
import com.circleup.auth.repository.AuthUserRepository;
import com.circleup.auth.security.JwtService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;

/**
 * Core authentication business logic for user registration and credential login.
 */
@Service
public class AuthService {

	private static final String INVALID_CREDENTIALS_MESSAGE = "Invalid email or password.";

	private final AuthUserRepository authUserRepository;
	private final PasswordEncoder passwordEncoder;
	private final JwtService jwtService;
	private final JwtProperties jwtProperties;

	public AuthService(
			AuthUserRepository authUserRepository,
			PasswordEncoder passwordEncoder,
			JwtService jwtService,
			JwtProperties jwtProperties
	) {
		this.authUserRepository = authUserRepository;
		this.passwordEncoder = passwordEncoder;
		this.jwtService = jwtService;
		this.jwtProperties = jwtProperties;
	}

	/**
	 * Registers a new member account with a normalized email and BCrypt password hash.
	 */
	@Transactional
	public AuthResponse register(RegisterRequest request) {
		String normalizedEmail = normalizeEmail(request.email());
		if (authUserRepository.existsByEmailIgnoreCase(normalizedEmail)) {
			throw new DuplicateEmailException("An account with this email already exists.");
		}

		String passwordHash = passwordEncoder.encode(request.password());
		AuthUser user = new AuthUser(normalizedEmail, passwordHash, PlatformRole.ROLE_USER);

		AuthUser savedUser;
		try {
			savedUser = authUserRepository.save(user);
		} catch (DataIntegrityViolationException ex) {
			throw new DuplicateEmailException("An account with this email already exists.");
		}

		return buildAuthResponse(savedUser);
	}

	/**
	 * Authenticates an existing user by email and BCrypt password and issues a JWT access token.
	 */
	@Transactional(readOnly = true)
	public AuthResponse login(LoginRequest request) {
		String normalizedEmail = normalizeEmail(request.email());
		AuthUser user = authUserRepository.findByEmailIgnoreCase(normalizedEmail)
				.orElseThrow(() -> new InvalidCredentialsException(INVALID_CREDENTIALS_MESSAGE));

		// Verify password before checking account status to avoid leaking whether an account is disabled.
		if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
			throw new InvalidCredentialsException(INVALID_CREDENTIALS_MESSAGE);
		}

		if (!user.isEnabled()) {
			throw new AccountDisabledException("This account has been disabled.");
		}

		return buildAuthResponse(user);
	}

	private AuthResponse buildAuthResponse(AuthUser user) {
		List<String> roles = List.of(user.getRole().name());
		String accessToken = jwtService.generateAccessToken(user.getId().toString(), roles);
		long expiresInSeconds = jwtProperties.getAccessTokenExpiration().toSeconds();

		return AuthResponse.bearer(
				accessToken,
				expiresInSeconds,
				new AuthResponse.UserSummary(user.getId(), user.getEmail(), roles)
		);
	}

	private String normalizeEmail(String email) {
		if (email == null) {
			throw new IllegalArgumentException("Email must not be null.");
		}
		return email.trim().toLowerCase(Locale.ROOT);
	}
}
