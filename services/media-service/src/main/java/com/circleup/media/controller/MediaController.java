package com.circleup.media.controller;

import com.circleup.media.dto.CompleteUploadRequest;
import com.circleup.media.dto.CreateUploadUrlRequest;
import com.circleup.media.dto.DownloadUrlResponse;
import com.circleup.media.dto.MediaItemResponse;
import com.circleup.media.dto.PageResponse;
import com.circleup.media.dto.PagedResponse;
import com.circleup.media.dto.UploadUrlResponse;
import com.circleup.media.service.MediaService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * REST endpoints for listing, retrieving, and uploading media items.
 */
@RestController
@RequestMapping("/api/media")
public class MediaController {

	private static final String ROLE_ADMIN = "ROLE_ADMIN";

	private final MediaService mediaService;

	public MediaController(MediaService mediaService) {
		this.mediaService = mediaService;
	}

	@PostMapping("/upload-url")
	public ResponseEntity<UploadUrlResponse> initiateUpload(
			@Valid @RequestBody CreateUploadUrlRequest request,
			Authentication authentication
	) {
		UUID authenticatedUserId = extractAuthenticatedUserId(authentication);
		boolean isAdmin = hasRole(authentication, ROLE_ADMIN);
		return ResponseEntity.status(HttpStatus.CREATED)
				.body(mediaService.initiateUpload(request, authenticatedUserId, isAdmin));
	}

	@PostMapping("/complete")
	public ResponseEntity<MediaItemResponse> completeUpload(
			@Valid @RequestBody CompleteUploadRequest request,
			Authentication authentication
	) {
		UUID authenticatedUserId = extractAuthenticatedUserId(authentication);
		return ResponseEntity.ok(mediaService.completeUpload(request, authenticatedUserId));
	}

	@GetMapping("/groups/{groupId}/items")
	public ResponseEntity<PagedResponse<MediaItemResponse>> listGroupMedia(
			@PathVariable UUID groupId,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size,
			Authentication authentication
	) {
		UUID authenticatedUserId = extractAuthenticatedUserId(authentication);
		boolean isAdmin = hasRole(authentication, ROLE_ADMIN);
		return ResponseEntity.ok(mediaService.listGroupMedia(groupId, authenticatedUserId, isAdmin, page, size));
	}

	@GetMapping("/albums/{albumId}/items")
	public ResponseEntity<PageResponse<MediaItemResponse>> listAlbumMedia(
			@PathVariable UUID albumId,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size,
			Authentication authentication
	) {
		UUID authenticatedUserId = extractAuthenticatedUserId(authentication);
		boolean isAdmin = hasRole(authentication, ROLE_ADMIN);
		return ResponseEntity.ok(mediaService.listAlbumMedia(albumId, authenticatedUserId, isAdmin, page, size));
	}

	@GetMapping("/{mediaId}")
	public ResponseEntity<MediaItemResponse> getMediaItem(
			@PathVariable UUID mediaId,
			Authentication authentication
	) {
		UUID authenticatedUserId = extractAuthenticatedUserId(authentication);
		boolean isAdmin = hasRole(authentication, ROLE_ADMIN);
		return ResponseEntity.ok(mediaService.getMediaItemById(mediaId, authenticatedUserId, isAdmin));
	}

	@GetMapping("/{mediaId}/download-url")
	public ResponseEntity<DownloadUrlResponse> generateDownloadUrl(
			@PathVariable UUID mediaId,
			Authentication authentication
	) {
		UUID authenticatedUserId = extractAuthenticatedUserId(authentication);
		boolean isAdmin = hasRole(authentication, ROLE_ADMIN);
		return ResponseEntity.ok(mediaService.generateDownloadUrl(mediaId, authenticatedUserId, isAdmin));
	}

	@GetMapping("/items/{mediaId}")
	public ResponseEntity<MediaItemResponse> getMediaItemById(
			@PathVariable UUID mediaId,
			Authentication authentication
	) {
		UUID authenticatedUserId = extractAuthenticatedUserId(authentication);
		boolean isAdmin = hasRole(authentication, ROLE_ADMIN);
		return ResponseEntity.ok(mediaService.getMediaItemById(mediaId, authenticatedUserId, isAdmin));
	}

	@PostMapping("/{mediaId}/cancel")
	public ResponseEntity<Void> cancelUpload(
			@PathVariable UUID mediaId,
			Authentication authentication
	) {
		UUID authenticatedUserId = extractAuthenticatedUserId(authentication);
		boolean isAdmin = hasRole(authentication, ROLE_ADMIN);
		mediaService.cancelUpload(mediaId, authenticatedUserId, isAdmin);
		return ResponseEntity.noContent().build();
	}

	@DeleteMapping("/{mediaId}")
	public ResponseEntity<Void> deleteMediaItem(
			@PathVariable UUID mediaId,
			Authentication authentication
	) {
		UUID authenticatedUserId = extractAuthenticatedUserId(authentication);
		boolean isAdmin = hasRole(authentication, ROLE_ADMIN);
		mediaService.deleteMediaItem(mediaId, authenticatedUserId, isAdmin);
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
