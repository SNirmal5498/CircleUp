package com.circleup.media.controller;

import com.circleup.media.dto.AlbumResponse;
import com.circleup.media.dto.CreateAlbumRequest;
import com.circleup.media.service.AlbumService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * REST endpoints for managing media albums.
 */
@RestController
@RequestMapping("/api/media/albums")
public class AlbumController {

	private final AlbumService albumService;

	public AlbumController(AlbumService albumService) {
		this.albumService = albumService;
	}

	@PostMapping
	public ResponseEntity<AlbumResponse> createAlbum(
			@Valid @RequestBody CreateAlbumRequest request,
			Authentication authentication
	) {
		UUID authenticatedUserId = extractAuthenticatedUserId(authentication);
		AlbumResponse response = albumService.createAlbum(request, authenticatedUserId);
		return ResponseEntity.status(HttpStatus.CREATED).body(response);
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
