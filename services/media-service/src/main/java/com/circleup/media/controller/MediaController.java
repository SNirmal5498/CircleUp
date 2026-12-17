package com.circleup.media.controller;

import com.circleup.media.dto.MediaItemResponse;
import com.circleup.media.dto.PagedResponse;
import com.circleup.media.service.MediaService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * REST endpoints for listing and managing media items.
 */
@RestController
@RequestMapping("/api/media")
public class MediaController {

	private static final String ROLE_ADMIN = "ROLE_ADMIN";

	private final MediaService mediaService;

	public MediaController(MediaService mediaService) {
		this.mediaService = mediaService;
	}

	@GetMapping("/groups/{groupId}/items")
	public ResponseEntity<PagedResponse<MediaItemResponse>> listGroupMedia(
			@PathVariable UUID groupId,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size,
			Authentication authentication
	) {
		UUID authenticatedUserId = extractAuthenticatedUserId(authentication);
		boolean isAdmin = authentication.getAuthorities().stream()
				.anyMatch(authority -> ROLE_ADMIN.equals(authority.getAuthority()));
		return ResponseEntity.ok(mediaService.listGroupMedia(groupId, authenticatedUserId, isAdmin, page, size));
	}

	@GetMapping("/items/{mediaId}")
	public ResponseEntity<MediaItemResponse> getMediaItemById(
			@PathVariable UUID mediaId,
			Authentication authentication
	) {
		UUID authenticatedUserId = extractAuthenticatedUserId(authentication);
		boolean isAdmin = authentication.getAuthorities().stream()
				.anyMatch(authority -> ROLE_ADMIN.equals(authority.getAuthority()));
		return ResponseEntity.ok(mediaService.getMediaItemById(mediaId, authenticatedUserId, isAdmin));
	}

	private UUID extractAuthenticatedUserId(Authentication authentication) {
		if (authentication == null || authentication.getName() == null || authentication.getName().isBlank()) {
			throw new InsufficientAuthenticationException("Authenticated user identity is missing.");
		}
		try {
			return UUID.fromString(authentication.getName());
		} catch (IllegalArgumentException ex) {
			throw new InsufficientAuthenticationException("Authenticated user subject must be a valid UUID.");
		}
	}
}
