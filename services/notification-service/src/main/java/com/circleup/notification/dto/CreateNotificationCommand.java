package com.circleup.notification.dto;

import com.circleup.notification.entity.NotificationReferenceType;
import com.circleup.notification.entity.NotificationType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/**
 * Internal-only service command for creating a notification.
 * Never exposed directly to unauthenticated or external browser callers.
 */
public record CreateNotificationCommand(
		@NotNull(message = "recipientUserId is required")
		UUID recipientUserId,
		UUID actorUserId,
		@NotNull(message = "type is required")
		NotificationType type,
		@NotBlank(message = "title is required")
		@Size(max = 160, message = "title must not exceed 160 characters")
		String title,
		@NotBlank(message = "body is required")
		@Size(max = 500, message = "body must not exceed 500 characters")
		String body,
		NotificationReferenceType referenceType,
		UUID referenceId,
		UUID groupId,
		@Size(max = 180, message = "dedupKey must not exceed 180 characters")
		String dedupKey
) {
}
