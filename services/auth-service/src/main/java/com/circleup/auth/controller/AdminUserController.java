package com.circleup.auth.controller;

import com.circleup.auth.dto.AdminUserPageResponse;
import com.circleup.auth.dto.AdminUserResponse;
import com.circleup.auth.dto.ApiErrorResponse;
import com.circleup.auth.dto.UpdateUserRoleRequest;
import com.circleup.auth.dto.UpdateUserStatusRequest;
import com.circleup.auth.exception.AdminOperationNotAllowedException;
import com.circleup.auth.exception.InvalidCredentialsException;
import com.circleup.auth.model.AuthAuditEventType;
import com.circleup.auth.model.AuthAuditOutcome;
import com.circleup.auth.service.AdminUserService;
import com.circleup.auth.service.AuthAuditService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Administrative user management endpoints protected by ROLE_ADMIN authorization.
 */
@RestController
@RequestMapping("/api/admin/users")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Admin User Management", description = "ROLE_ADMIN endpoints for listing, inspecting, and managing accounts")
@SecurityRequirement(name = "bearerAuth")
public class AdminUserController {

	private final AdminUserService adminUserService;
	private final AuthAuditService auditService;

	public AdminUserController(AdminUserService adminUserService, AuthAuditService auditService) {
		this.adminUserService = adminUserService;
		this.auditService = auditService;
	}

	@GetMapping
	@Operation(summary = "List user accounts", description = "Paginated user listing with optional email, status, and role filters sorted by creation timestamp.")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Users retrieved"),
			@ApiResponse(responseCode = "400", description = "Invalid query parameter", content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))),
			@ApiResponse(responseCode = "401", description = "Authentication required", content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))),
			@ApiResponse(responseCode = "403", description = "Admin role required", content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
	})
	public ResponseEntity<AdminUserPageResponse> listUsers(
			@RequestParam(required = false) String email,
			@RequestParam(required = false) Boolean enabled,
			@RequestParam(required = false) String role,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size,
			@RequestParam(defaultValue = "desc") String sort,
			Authentication authentication,
			HttpServletRequest request
	) {
		UUID adminId = requireAdminUserId(authentication);
		AdminUserPageResponse response = adminUserService.listUsers(email, enabled, role, page, size, sort);

		Map<String, String> metadata = new LinkedHashMap<>();
		metadata.put("page", String.valueOf(response.page()));
		metadata.put("size", String.valueOf(response.size()));
		metadata.put("resultCount", String.valueOf(response.items().size()));
		metadata.put("hasEmailFilter", String.valueOf(email != null && !email.isBlank()));
		if (enabled != null) {
			metadata.put("enabledFilter", String.valueOf(enabled));
		}
		if (role != null && !role.isBlank()) {
			metadata.put("roleFilter", role.trim());
		}

		auditService.record(
				AuthAuditEventType.ADMIN_USER_LISTED,
				AuthAuditOutcome.SUCCESS,
				adminId,
				request,
				metadata
		);
		return ResponseEntity.ok(response);
	}

	@GetMapping("/{id}")
	@Operation(summary = "Get user account details", description = "Returns safe account details for the specified user UUID.")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "User retrieved"),
			@ApiResponse(responseCode = "401", description = "Authentication required", content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))),
			@ApiResponse(responseCode = "403", description = "Admin role required", content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))),
			@ApiResponse(responseCode = "404", description = "User not found", content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
	})
	public ResponseEntity<AdminUserResponse> getUserById(
			@PathVariable UUID id,
			Authentication authentication,
			HttpServletRequest request
	) {
		UUID adminId = requireAdminUserId(authentication);
		AdminUserResponse response = adminUserService.getUserById(id);

		auditService.record(
				AuthAuditEventType.ADMIN_USER_DETAILS_VIEWED,
				AuthAuditOutcome.SUCCESS,
				adminId,
				request,
				Map.of("targetUserId", id.toString())
		);
		return ResponseEntity.ok(response);
	}

	@PatchMapping("/{id}/status")
	@Operation(summary = "Enable or disable a user account", description = "Updates account enabled status and revokes all refresh-token families when disabling.")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "User status updated"),
			@ApiResponse(responseCode = "400", description = "Invalid request", content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))),
			@ApiResponse(responseCode = "401", description = "Authentication required", content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))),
			@ApiResponse(responseCode = "403", description = "Admin role required", content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))),
			@ApiResponse(responseCode = "404", description = "User not found", content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))),
			@ApiResponse(responseCode = "409", description = "Operation violates admin safety rules", content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
	})
	public ResponseEntity<AdminUserResponse> updateUserStatus(
			@PathVariable UUID id,
			@Valid @RequestBody UpdateUserStatusRequest body,
			Authentication authentication,
			HttpServletRequest request
	) {
		UUID adminId = requireAdminUserId(authentication);
		AdminUserService.StatusChangeResult result;
		try {
			result = adminUserService.updateUserStatus(adminId, id, Boolean.TRUE.equals(body.enabled()));
		} catch (AdminOperationNotAllowedException ex) {
			auditService.record(
					AuthAuditEventType.ADMIN_ACTION_DENIED,
					AuthAuditOutcome.FAILURE,
					adminId,
					request,
					Map.of("targetUserId", id.toString(), "reason", "status_safety_guard")
			);
			throw ex;
		}

		AuthAuditEventType eventType = Boolean.TRUE.equals(body.enabled())
				? AuthAuditEventType.ADMIN_USER_ENABLED
				: AuthAuditEventType.ADMIN_USER_DISABLED;

		auditService.record(
				eventType,
				AuthAuditOutcome.SUCCESS,
				adminId,
				request,
				Map.of(
						"targetUserId", id.toString(),
						"enabled", String.valueOf(result.user().enabled()),
						"changed", String.valueOf(result.changed())
				)
		);
		if (result.versionIncremented()) {
			auditService.record(
					AuthAuditEventType.TOKEN_VERSION_INCREMENTED,
					AuthAuditOutcome.SUCCESS,
					adminId,
					request,
					Map.of(
							"targetUserId", id.toString(),
							"reason", Boolean.TRUE.equals(body.enabled()) ? "account_enabled" : "account_disabled",
							"newVersion", String.valueOf(result.tokenVersion())
					)
			);
		}
		return ResponseEntity.ok(result.user());
	}

	@PatchMapping("/{id}/role")
	@Operation(summary = "Change a user account role", description = "Changes a user's platform role while preventing self-demotion and last-admin removal.")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "User role updated"),
			@ApiResponse(responseCode = "400", description = "Invalid role", content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))),
			@ApiResponse(responseCode = "401", description = "Authentication required", content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))),
			@ApiResponse(responseCode = "403", description = "Admin role required", content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))),
			@ApiResponse(responseCode = "404", description = "User not found", content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))),
			@ApiResponse(responseCode = "409", description = "Operation violates admin safety rules", content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
	})
	public ResponseEntity<AdminUserResponse> updateUserRole(
			@PathVariable UUID id,
			@Valid @RequestBody UpdateUserRoleRequest body,
			Authentication authentication,
			HttpServletRequest request
	) {
		UUID adminId = requireAdminUserId(authentication);
		AdminUserService.RoleChangeResult result;
		try {
			result = adminUserService.updateUserRole(adminId, id, body.role());
		} catch (AdminOperationNotAllowedException ex) {
			auditService.record(
					AuthAuditEventType.ADMIN_ACTION_DENIED,
					AuthAuditOutcome.FAILURE,
					adminId,
					request,
					Map.of("targetUserId", id.toString(), "reason", "role_safety_guard")
			);
			throw ex;
		}

		auditService.record(
				AuthAuditEventType.ADMIN_USER_ROLE_CHANGED,
				AuthAuditOutcome.SUCCESS,
				adminId,
				request,
				Map.of(
						"targetUserId", id.toString(),
						"previousRole", result.previousRole().name(),
						"newRole", result.newRole().name(),
						"changed", String.valueOf(result.changed())
				)
		);
		if (result.versionIncremented()) {
			auditService.record(
					AuthAuditEventType.TOKEN_VERSION_INCREMENTED,
					AuthAuditOutcome.SUCCESS,
					adminId,
					request,
					Map.of(
							"targetUserId", id.toString(),
							"reason", "role_changed",
							"newVersion", String.valueOf(result.tokenVersion())
					)
			);
		}
		return ResponseEntity.ok(result.user());
	}

	private static UUID requireAdminUserId(Authentication authentication) {
		if (authentication == null || authentication.getPrincipal() == null) {
			throw new InvalidCredentialsException("Authentication is required.");
		}
		try {
			return UUID.fromString(authentication.getPrincipal().toString());
		} catch (IllegalArgumentException ex) {
			throw new InvalidCredentialsException("Authentication is required.");
		}
	}
}
