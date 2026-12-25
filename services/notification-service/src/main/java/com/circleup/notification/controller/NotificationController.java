package com.circleup.notification.controller;

import com.circleup.notification.dto.NotificationPreferenceResponse;
import com.circleup.notification.dto.NotificationResponse;
import com.circleup.notification.dto.PageResponse;
import com.circleup.notification.dto.UnreadCountResponse;
import com.circleup.notification.dto.UpdateNotificationPreferencesRequest;
import com.circleup.notification.service.NotificationService;
import jakarta.validation.Valid;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

	private static final int MAX_PAGE_SIZE = 100;

	private final NotificationService notificationService;

	public NotificationController(NotificationService notificationService) {
		this.notificationService = notificationService;
	}

	@GetMapping
	public ResponseEntity<PageResponse<NotificationResponse>> listNotifications(
			@RequestParam(defaultValue = "false") boolean unreadOnly,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size,
			Authentication authentication
	) {
		UUID userId = UUID.fromString(authentication.getName());
		return ResponseEntity.ok(
				notificationService.listNotifications(userId, unreadOnly, clampPageable(page, size))
		);
	}

	@GetMapping("/unread-count")
	public ResponseEntity<UnreadCountResponse> getUnreadCount(Authentication authentication) {
		UUID userId = UUID.fromString(authentication.getName());
		return ResponseEntity.ok(notificationService.getUnreadCount(userId));
	}

	@PatchMapping("/{id}/read")
	public ResponseEntity<NotificationResponse> markAsRead(
			@PathVariable UUID id,
			Authentication authentication
	) {
		UUID userId = UUID.fromString(authentication.getName());
		return ResponseEntity.ok(notificationService.markAsRead(userId, id));
	}

	@PostMapping("/read-all")
	public ResponseEntity<Map<String, Integer>> markAllAsRead(Authentication authentication) {
		UUID userId = UUID.fromString(authentication.getName());
		return ResponseEntity.ok(notificationService.markAllAsRead(userId));
	}

	@GetMapping("/preferences")
	public ResponseEntity<NotificationPreferenceResponse> getPreferences(Authentication authentication) {
		UUID userId = UUID.fromString(authentication.getName());
		return ResponseEntity.ok(notificationService.getPreferences(userId));
	}

	@PutMapping("/preferences")
	public ResponseEntity<NotificationPreferenceResponse> updatePreferences(
			@Valid @RequestBody UpdateNotificationPreferencesRequest request,
			Authentication authentication
	) {
		UUID userId = UUID.fromString(authentication.getName());
		return ResponseEntity.ok(notificationService.updatePreferences(userId, request));
	}

	private static Pageable clampPageable(int page, int size) {
		int safePage = Math.max(0, page);
		int safeSize = Math.min(Math.max(1, size), MAX_PAGE_SIZE);
		return PageRequest.of(safePage, safeSize);
	}
}
