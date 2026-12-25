package com.circleup.notification.dto;

import com.circleup.notification.entity.Notification;
import com.circleup.notification.entity.NotificationReferenceType;
import com.circleup.notification.entity.NotificationType;

import java.time.Instant;
import java.util.UUID;

public record NotificationResponse(
		UUID id,
		UUID actorUserId,
		NotificationType type,
		String title,
		String body,
		NotificationReferenceType referenceType,
		UUID referenceId,
		UUID groupId,
		boolean read,
		Instant readAt,
		Instant createdAt
) {
	public static NotificationResponse from(Notification notification) {
		return new NotificationResponse(
				notification.getId(),
				notification.getActorUserId(),
				notification.getType(),
				notification.getTitle(),
				notification.getBody(),
				notification.getReferenceType(),
				notification.getReferenceId(),
				notification.getGroupId(),
				notification.isRead(),
				notification.getReadAt(),
				notification.getCreatedAt()
		);
	}
}
