package com.circleup.auth.service;

import com.circleup.auth.dto.AdminUserPageResponse;
import com.circleup.auth.dto.AdminUserResponse;
import com.circleup.auth.exception.AdminOperationNotAllowedException;
import com.circleup.auth.exception.InvalidAdminRequestException;
import com.circleup.auth.exception.UserNotFoundException;
import com.circleup.auth.model.AuthUser;
import com.circleup.auth.model.PlatformRole;
import com.circleup.auth.repository.AuthUserRepository;
import com.circleup.auth.security.AccessTokenVersionStore;
import com.circleup.auth.security.RefreshTokenStore;
import jakarta.persistence.criteria.Predicate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Administrative user management service enforcing safety invariants around self-lockout,
 * self-demotion, last-active-administrator protection, pagination bounds, and session revocation.
 */
@Service
public class AdminUserService {

	public static final int DEFAULT_PAGE = 0;
	public static final int DEFAULT_PAGE_SIZE = 20;
	public static final int MAX_PAGE_SIZE = 100;
	public static final int MAX_EMAIL_FILTER_LENGTH = 255;

	private final AuthUserRepository authUserRepository;
	private final RefreshTokenStore refreshTokenStore;
	private final AccessTokenVersionStore tokenVersionStore;

	public AdminUserService(
			AuthUserRepository authUserRepository,
			RefreshTokenStore refreshTokenStore
	) {
		this(authUserRepository, refreshTokenStore, null);
	}

	@Autowired
	public AdminUserService(
			AuthUserRepository authUserRepository,
			RefreshTokenStore refreshTokenStore,
			AccessTokenVersionStore tokenVersionStore
	) {
		this.authUserRepository = authUserRepository;
		this.refreshTokenStore = refreshTokenStore;
		this.tokenVersionStore = tokenVersionStore;
	}

	/**
	 * Returns a paginated, safely filtered listing of users sorted by creation timestamp.
	 */
	@Transactional(readOnly = true)
	public AdminUserPageResponse listUsers(
			String emailQuery,
			Boolean enabledFilter,
			String roleFilter,
			int page,
			int size,
			String sortDirection
	) {
		validatePagination(page, size);
		Sort.Direction direction = parseSortDirection(sortDirection);
		PlatformRole parsedRole = parseOptionalRole(roleFilter);
		String sanitizedEmail = sanitizeEmailFilter(emailQuery);

		Pageable pageable = PageRequest.of(page, size, Sort.by(direction, "createdAt"));
		Specification<AuthUser> spec = buildSpecification(sanitizedEmail, enabledFilter, parsedRole);
		Page<AdminUserResponse> results = authUserRepository.findAll(spec, pageable)
				.map(AdminUserResponse::from);
		return AdminUserPageResponse.from(results);
	}

	/**
	 * Loads a single user's safe administrative details by UUID.
	 */
	@Transactional(readOnly = true)
	public AdminUserResponse getUserById(UUID targetUserId) {
		AuthUser user = authUserRepository.findById(targetUserId)
				.orElseThrow(() -> new UserNotFoundException("User not found."));
		return AdminUserResponse.from(user);
	}

	/**
	 * Enables or disables a user account.
	 * Uses pessimistic write locking on active ROLE_ADMIN rows before inspecting/updating state
	 * so concurrent requests cannot disable the last active administrator.
	 * Both disabling and re-enabling increment token_version so old access JWTs cannot be reused.
	 */
	@Transactional
	public StatusChangeResult updateUserStatus(UUID actingAdminId, UUID targetUserId, boolean enabled) {
		List<AuthUser> lockedActiveAdmins = null;
		if (!enabled) {
			lockedActiveAdmins = authUserRepository.findActiveByRoleForUpdate(PlatformRole.ROLE_ADMIN);
		}

		AuthUser target = authUserRepository.findById(targetUserId)
				.orElseThrow(() -> new UserNotFoundException("User not found."));

		if (!enabled && actingAdminId.equals(targetUserId)) {
			throw new AdminOperationNotAllowedException("Administrators cannot disable their own account.");
		}

		if (!enabled && target.getRole() == PlatformRole.ROLE_ADMIN && target.isEnabled()) {
			assertNotLastActiveAdmin(lockedActiveAdmins, "Cannot disable the last active administrator account.");
		}

		boolean changed = target.isEnabled() != enabled;
		boolean versionIncremented = false;
		if (changed) {
			target.setEnabled(enabled);
			target.incrementTokenVersion();
			target = authUserRepository.saveAndFlush(target);
			versionIncremented = true;
		}

		if (!enabled && refreshTokenStore != null) {
			refreshTokenStore.revokeAllForUser(target.getId());
		}

		if (tokenVersionStore != null && (changed || !enabled)) {
			tokenVersionStore.syncUserVersion(target.getId(), target.getTokenVersion(), target.isEnabled());
		}

		return new StatusChangeResult(
				AdminUserResponse.from(target),
				changed,
				versionIncremented,
				target.getTokenVersion()
		);
	}

	/**
	 * Changes a user's platform role using pessimistic write locking on active ROLE_ADMIN rows
	 * to prevent self-demotion and concurrent removal of the last active administrator.
	 * Changing a role increments token_version and revokes refresh-token families immediately.
	 */
	@Transactional
	public RoleChangeResult updateUserRole(UUID actingAdminId, UUID targetUserId, String requestedRole) {
		PlatformRole newRole = parseRequiredRole(requestedRole);

		List<AuthUser> lockedActiveAdmins = null;
		if (newRole != PlatformRole.ROLE_ADMIN) {
			lockedActiveAdmins = authUserRepository.findActiveByRoleForUpdate(PlatformRole.ROLE_ADMIN);
		}

		AuthUser target = authUserRepository.findById(targetUserId)
				.orElseThrow(() -> new UserNotFoundException("User not found."));

		if (actingAdminId.equals(targetUserId) && newRole != PlatformRole.ROLE_ADMIN) {
			throw new AdminOperationNotAllowedException("Administrators cannot remove their own admin role.");
		}

		PlatformRole previousRole = target.getRole();
		if (previousRole == PlatformRole.ROLE_ADMIN
				&& newRole != PlatformRole.ROLE_ADMIN
				&& target.isEnabled()) {
			assertNotLastActiveAdmin(lockedActiveAdmins, "Cannot demote the last active administrator account.");
		}

		boolean changed = previousRole != newRole;
		boolean versionIncremented = false;
		if (changed) {
			target.setRole(newRole);
			target.incrementTokenVersion();
			target = authUserRepository.saveAndFlush(target);
			versionIncremented = true;
			if (refreshTokenStore != null) {
				refreshTokenStore.revokeAllForUser(target.getId());
			}
			if (tokenVersionStore != null) {
				tokenVersionStore.syncUserVersion(target.getId(), target.getTokenVersion(), target.isEnabled());
			}
		}

		return new RoleChangeResult(
				AdminUserResponse.from(target),
				previousRole,
				newRole,
				changed,
				versionIncremented,
				target.getTokenVersion()
		);
	}

	private void assertNotLastActiveAdmin(List<AuthUser> lockedActiveAdmins, String message) {
		int activeAdmins = lockedActiveAdmins != null
				? lockedActiveAdmins.size()
				: (int) authUserRepository.countByRoleAndEnabledTrue(PlatformRole.ROLE_ADMIN);
		if (activeAdmins <= 1) {
			throw new AdminOperationNotAllowedException(message);
		}
	}

	private static void validatePagination(int page, int size) {
		if (page < 0) {
			throw new InvalidAdminRequestException("page must be greater than or equal to 0.");
		}
		if (size < 1 || size > MAX_PAGE_SIZE) {
			throw new InvalidAdminRequestException("size must be between 1 and " + MAX_PAGE_SIZE + ".");
		}
	}

	private static Sort.Direction parseSortDirection(String sortDirection) {
		if (sortDirection == null || sortDirection.isBlank() || "desc".equalsIgnoreCase(sortDirection.trim())) {
			return Sort.Direction.DESC;
		}
		if ("asc".equalsIgnoreCase(sortDirection.trim())) {
			return Sort.Direction.ASC;
		}
		throw new InvalidAdminRequestException("sort must be either 'asc' or 'desc'.");
	}

	private static PlatformRole parseOptionalRole(String rawRole) {
		if (rawRole == null || rawRole.isBlank()) {
			return null;
		}
		return parseRequiredRole(rawRole);
	}

	private static PlatformRole parseRequiredRole(String rawRole) {
		if (rawRole == null || rawRole.isBlank()) {
			throw new InvalidAdminRequestException("role must be one of: ROLE_USER, ROLE_ADMIN.");
		}
		try {
			return PlatformRole.valueOf(rawRole.trim().toUpperCase(Locale.ROOT));
		} catch (IllegalArgumentException ex) {
			throw new InvalidAdminRequestException("Invalid role. Allowed values: ROLE_USER, ROLE_ADMIN.");
		}
	}

	private static String sanitizeEmailFilter(String emailQuery) {
		if (emailQuery == null || emailQuery.isBlank()) {
			return null;
		}
		String trimmed = emailQuery.trim().toLowerCase(Locale.ROOT);
		if (trimmed.length() > MAX_EMAIL_FILTER_LENGTH) {
			throw new InvalidAdminRequestException("email filter must not exceed " + MAX_EMAIL_FILTER_LENGTH + " characters.");
		}
		return trimmed;
	}

	private static Specification<AuthUser> buildSpecification(
			String emailQuery,
			Boolean enabledFilter,
			PlatformRole roleFilter
	) {
		return (root, query, cb) -> {
			List<Predicate> predicates = new ArrayList<>();
			if (emailQuery != null) {
				String escaped = emailQuery
						.replace("\\", "\\\\")
						.replace("%", "\\%")
						.replace("_", "\\_");
				predicates.add(cb.like(cb.lower(root.get("email")), "%" + escaped + "%", '\\'));
			}
			if (enabledFilter != null) {
				predicates.add(cb.equal(root.get("enabled"), enabledFilter));
			}
			if (roleFilter != null) {
				predicates.add(cb.equal(root.get("role"), roleFilter));
			}
			return cb.and(predicates.toArray(new Predicate[0]));
		};
	}

	public record StatusChangeResult(
			AdminUserResponse user,
			boolean changed,
			boolean versionIncremented,
			long tokenVersion
	) {
	}

	public record RoleChangeResult(
			AdminUserResponse user,
			PlatformRole previousRole,
			PlatformRole newRole,
			boolean changed,
			boolean versionIncremented,
			long tokenVersion
	) {
	}
}
