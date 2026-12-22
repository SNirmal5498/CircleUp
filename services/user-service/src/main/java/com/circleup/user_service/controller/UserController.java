package com.circleup.user_service.controller;

import java.util.List;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.circleup.user_service.dto.UserBatchLookupRequestDTO;
import com.circleup.user_service.dto.UserCreateRequestDTO;
import com.circleup.user_service.dto.UserResponseDTO;
import com.circleup.user_service.dto.UserSearchResultDTO;
import com.circleup.user_service.dto.UserUpdateRequestDTO;
import com.circleup.user_service.security.JwtClaimsValidator;
import com.circleup.user_service.service.UserService;

/**
 * HTTP boundary for user profiles.
 *
 * Endpoints (all require a verified Bearer JWT):
 *   POST /api/users          create the authenticated user's profile (201, sub -> userId)
 *   GET  /api/users/me       read the authenticated user's own profile (200)
 *   GET  /api/users/{userId} read any profile as an authenticated caller (200)
 *   PUT  /api/users/{userId} update own profile, or any profile if ROLE_ADMIN (200 / 403)
 *
 * The controller derives caller identity solely from the verified JWT /
 * Spring Security {@link Authentication} — never from URL parameters or body fields.
 */
@RestController
@RequestMapping("/api/users")
public class UserController {

    private static final String ADMIN_AUTHORITY = "ROLE_ADMIN";

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @PostMapping
    public ResponseEntity<UserResponseDTO> createUser(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody UserCreateRequestDTO request) {
        String authenticatedUserId = JwtClaimsValidator.canonicalUuid(jwt.getSubject());
        UserResponseDTO created = userService.createUser(authenticatedUserId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping("/me")
    public UserResponseDTO getCurrentUser(@AuthenticationPrincipal Jwt jwt) {
        return userService.getUserById(JwtClaimsValidator.canonicalUuid(jwt.getSubject()));
    }

    @GetMapping("/search")
    public List<UserSearchResultDTO> searchUsers(
            @RequestParam("q") String query,
            @RequestParam(name = "limit", defaultValue = "10") int limit,
            @AuthenticationPrincipal Jwt jwt) {
        String callerUserId = JwtClaimsValidator.canonicalUuid(jwt.getSubject());
        return userService.searchUsers(query, callerUserId, limit);
    }

    @PostMapping("/batch")
    public List<UserSearchResultDTO> batchLookupUsers(
            @Valid @RequestBody UserBatchLookupRequestDTO request) {
        List<String> normalizedIds = request.userIds().stream()
                .filter(id -> id != null && !id.isBlank())
                .map(this::normalizeIfUuid)
                .toList();
        return userService.getUsersByIds(normalizedIds);
    }

    @GetMapping("/{userId}")
    public UserResponseDTO getUserById(@PathVariable String userId) {
        return userService.getUserById(normalizeIfUuid(userId));
    }

    @PutMapping("/{userId}")
    public UserResponseDTO updateUser(
            @PathVariable String userId,
            Authentication authentication,
            @Valid @RequestBody UserUpdateRequestDTO request) {
        if (authentication == null) {
            throw new AccessDeniedException("Authentication is required to update a profile.");
        }
        String targetUserId = normalizeIfUuid(userId);
        String callerUserId = normalizeIfUuid(authentication.getName());
        boolean isOwner = targetUserId.equals(callerUserId);
        boolean isAdmin = authentication.getAuthorities().stream()
                .anyMatch(authority -> ADMIN_AUTHORITY.equals(authority.getAuthority()));
        if (!isOwner && !isAdmin) {
            throw new AccessDeniedException("You are not allowed to update another user's profile.");
        }
        return userService.updateUser(targetUserId, request);
    }

    private String normalizeIfUuid(String userId) {
        return JwtClaimsValidator.isValidUuid(userId)
                ? JwtClaimsValidator.canonicalUuid(userId)
                : userId;
    }
}
