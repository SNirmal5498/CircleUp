package com.circleup.media.controller;

import com.circleup.media.service.AvatarService;
import com.circleup.media.service.AvatarService.AvatarPayloadTooLargeException;
import com.circleup.media.service.AvatarService.AvatarUploadResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Authenticated upload and public read endpoints for user profile avatars.
 * Stores resized 512x512 EXIF-stripped PNGs in the shared MinIO bucket.
 */
@RestController
@RequestMapping("/api/media/avatars")
public class AvatarController {

	private static final Logger log = LoggerFactory.getLogger(AvatarController.class);

	private final AvatarService avatarService;

	public AvatarController(AvatarService avatarService) {
		this.avatarService = avatarService;
	}

	@PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	public ResponseEntity<?> uploadAvatar(@RequestParam("file") MultipartFile file) {
		if (file == null || file.isEmpty()) {
			return ResponseEntity.badRequest()
					.body(Map.of("code", "INVALID_FILE", "message", "Please select an image file to upload."));
		}
		if (file.getSize() > avatarService.getMaxSizeBytes()) {
			long maxMb = Math.max(1L, Math.round(avatarService.getMaxSizeBytes() / (1024.0 * 1024.0)));
			return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE)
					.body(Map.of("code", "FILE_TOO_LARGE", "message", "Profile image must be " + maxMb + " MB or smaller."));
		}
		try {
			AvatarUploadResult result = avatarService.uploadAvatar(file.getBytes());
			return ResponseEntity.status(HttpStatus.CREATED).body(result);
		} catch (AvatarPayloadTooLargeException ex) {
			return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE)
					.body(Map.of("code", "FILE_TOO_LARGE", "message", ex.getMessage()));
		} catch (IllegalArgumentException ex) {
			return ResponseEntity.badRequest()
					.body(Map.of("code", "INVALID_FILE", "message", ex.getMessage()));
		} catch (IOException ex) {
			log.error("Failed to read uploaded avatar multipart stream", ex);
			return ResponseEntity.badRequest()
					.body(Map.of("code", "INVALID_FILE", "message", "Unable to read the uploaded file."));
		} catch (RuntimeException ex) {
			log.error("Avatar upload failed unexpectedly", ex);
			return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
					.body(Map.of("code", "UPLOAD_FAILED", "message", "Unable to upload profile image right now. Please try again."));
		}
	}

	@GetMapping("/{filename}")
	public ResponseEntity<byte[]> getAvatar(@PathVariable("filename") String filename) {
		return avatarService.getAvatarBytes(filename)
				.map(bytes -> ResponseEntity.ok()
						.contentType(MediaType.IMAGE_PNG)
						.cacheControl(CacheControl.maxAge(1, TimeUnit.DAYS).cachePublic())
						.body(bytes))
				.orElseGet(() -> ResponseEntity.notFound().build());
	}
}
