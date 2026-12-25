package com.circleup.notification.dto;

import jakarta.validation.constraints.NotNull;

public record UpdateNotificationPreferencesRequest(
		@NotNull(message = "inAppEnabled is required")
		Boolean inAppEnabled,
		@NotNull(message = "groupEventsEnabled is required")
		Boolean groupEventsEnabled,
		@NotNull(message = "expenseEventsEnabled is required")
		Boolean expenseEventsEnabled,
		@NotNull(message = "callEventsEnabled is required")
		Boolean callEventsEnabled,
		@NotNull(message = "reportEventsEnabled is required")
		Boolean reportEventsEnabled
) {
}
