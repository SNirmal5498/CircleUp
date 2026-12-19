package com.circleup.media.controller;

import com.circleup.media.dto.AlbumResponse;
import com.circleup.media.dto.CreateAlbumRequest;
import com.circleup.media.dto.UpdateAlbumRequest;
import com.circleup.media.service.AlbumService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * REST endpoints for managing media albums.
 */
@RestController
@RequestMapping("/api/media")
public class AlbumController {

	private static final String ROLE_ADMIN = "ROLE_ADMIN";

	private final AlbumService albumService;

	public AlbumController(AlbumService albumService) {
		this.albumService = albumService;
	}

	@PostMapping("/albums")
	public ResponseEntity<AlbumResponse> createAlbum(
			@Valid @RequestBody CreateAlbumRequest request,
			Authentication authentication
	) {
		UUID authenticatedUserId = extractAuthenticatedUserId(authentication);
		AlbumResponse response = albumService.createAlbum(request, authenticatedUserId);
		return ResponseEntity.status(HttpStatus.CREATED).body(response);
	}

	@GetMapping("/groups/{groupId}/albums")
	public ResponseEntity<List<AlbumResponse>> listGroupAlbums(
			@PathVariable UUID groupId,
			Authentication authentication
	) {
		UUID authenticatedUserId = extractAuthenticatedUserId(authentication);
		boolean isAdmin = hasRole(authentication, ROLE_ADMIN);
		return ResponseEntity.ok(albumService.listGroupAlbums(groupId, authenticatedUserId, isAdmin));
	}

	@GetMapping("/albums/{albumId}")
	public ResponseEntity<AlbumResponse> getAlbumById(
			@PathVariable UUID albumId,
			Authentication authentication
	) {
		UUID authenticatedUserId = extractAuthenticatedUserId(authentication);
		boolean isAdmin = hasRole(authentication, ROLE_ADMIN);
		return ResponseEntity.ok(albumService.getAlbumById(albumId, authenticatedUserId, isAdmin));
	}

	@PatchMapping("/albums/{albumId}")
	public ResponseEntity<AlbumResponse> updateAlbum(
			@PathVariable UUID albumId,
			@RequestBody UpdateAlbumRequest request,
			Authentication authentication
	) {
		UUID authenticatedUserId = extractAuthenticatedUserId(authentication);
		boolean isAdmin = hasRole(authentication, ROLE_ADMIN);
		return ResponseEntity.ok(albumService.updateAlbum(albumId, request, authenticatedUserId, isAdmin));
	}

	@DeleteMapping("/albums/{albumId}")
	public ResponseEntity<Void> deleteAlbum(
			@PathVariable UUID albumId,
			Authentication authentication
	) {
		UUID authenticatedUserId = extractAuthenticatedUserId(authentication);
		boolean isAdmin = hasRole(authentication, ROLE_ADMIN);
		albumService.deleteAlbum(albumId, authenticatedUserId, isAdmin);
		return ResponseEntity.noContent().build();
	}

	private boolean hasRole(Authentication authentication, String role) {
		return authentication.getAuthorities().stream()
				.anyMatch(authority -> role.equals(authority.getAuthority()));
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
