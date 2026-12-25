package com.circleup.notification.dto;

import com.circleup.notification.entity.NotificationPreference;

import java.time.Instant;
import java.util.UUID;

public record NotificationPreferenceResponse(
		UUID userId,
		boolean inAppEnabled,
		boolean groupEventsEnabled,
		boolean expenseEventsEnabled,
		boolean callEventsEnabled,
		boolean reportEventsEnabled,
		Instant updatedAt
) {
	public static NotificationPreferenceResponse from(NotificationPreference pref) {
		return new NotificationPreferenceResponse(
				pref.getUserId(),
				pref.isInAppEnabled(),
				pref.isGroupEventsEnabled(),
				pref.isExpenseEventsEnabled(),
				pref.isCallEventsEnabled(),
				pref.isReportEventsEnabled(),
				pref.getUpdatedAt()
		);
	}
}
