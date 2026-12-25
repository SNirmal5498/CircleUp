package com.circleup.notification.service;

import com.circleup.notification.dto.CreateNotificationCommand;
import com.circleup.notification.dto.NotificationResponse;
import com.circleup.notification.entity.Notification;
import com.circleup.notification.entity.NotificationPreference;
import com.circleup.notification.entity.NotificationReferenceType;
import com.circleup.notification.entity.NotificationType;
import com.circleup.notification.repository.NotificationPreferenceRepository;
import com.circleup.notification.repository.NotificationRepository;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class NotificationServiceTest {

	private static final Instant NOW = Instant.parse("2026-12-24T06:00:00Z");

	private NotificationRepository notificationRepository;
	private NotificationPreferenceRepository preferenceRepository;
	private NotificationService service;

	@BeforeEach
	void setUp() {
		notificationRepository = mock(NotificationRepository.class);
		preferenceRepository = mock(NotificationPreferenceRepository.class);
		Validator validator = Validation.buildDefaultValidatorFactory().getValidator();
		service = new NotificationService(
				notificationRepository,
				preferenceRepository,
				validator,
				Clock.fixed(NOW, ZoneOffset.UTC)
		);
	}

	@Test
	void createsNotificationWhenPreferencesAllow() {
		UUID recipientId = UUID.randomUUID();
		UUID groupId = UUID.randomUUID();
		when(preferenceRepository.findById(recipientId)).thenReturn(Optional.empty());
		when(notificationRepository.findByDedupKey("INV:1")).thenReturn(Optional.empty());
		when(notificationRepository.saveAndFlush(any(Notification.class))).thenAnswer(inv -> inv.getArgument(0));

		Optional<NotificationResponse> created = service.createNotification(new CreateNotificationCommand(
				recipientId,
				UUID.randomUUID(),
				NotificationType.GROUP_INVITATION,
				"New group invitation",
				"You were invited to Road Trip.",
				NotificationReferenceType.INVITATION,
				UUID.randomUUID(),
				groupId,
				"INV:1"
		));

		assertThat(created).isPresent();
		assertThat(created.get().title()).isEqualTo("New group invitation");
		assertThat(created.get().read()).isFalse();
	}

	@Test
	void suppressesNotificationWhenCategoryDisabled() {
		UUID recipientId = UUID.randomUUID();
		NotificationPreference pref = new NotificationPreference(recipientId, NOW);
		pref.update(true, true, false, true, true, NOW);
		when(preferenceRepository.findById(recipientId)).thenReturn(Optional.of(pref));

		Optional<NotificationResponse> result = service.createNotification(new CreateNotificationCommand(
				recipientId,
				null,
				NotificationType.EXPENSE_CREATED,
				"New expense",
				"Dinner was added.",
				NotificationReferenceType.EXPENSE,
				UUID.randomUUID(),
				UUID.randomUUID(),
				null
		));

		assertThat(result).isEmpty();
		verify(notificationRepository, never()).saveAndFlush(any());
	}

	@Test
	void returnsExistingNotificationForDuplicateDedupKey() {
		UUID recipientId = UUID.randomUUID();
		Notification existing = new Notification(
				UUID.randomUUID(),
				recipientId,
				null,
				NotificationType.CALL_STARTED,
				"Call started",
				"Join now.",
				NotificationReferenceType.CALL,
				UUID.randomUUID(),
				UUID.randomUUID(),
				"CALL:1",
				NOW
		);
		when(notificationRepository.findByDedupKey("CALL:1")).thenReturn(Optional.of(existing));

		Optional<NotificationResponse> result = service.createNotification(new CreateNotificationCommand(
				recipientId,
				null,
				NotificationType.CALL_STARTED,
				"Call started",
				"Join now.",
				NotificationReferenceType.CALL,
				existing.getReferenceId(),
				existing.getGroupId(),
				"CALL:1"
		));

		assertThat(result).isPresent();
		assertThat(result.get().id()).isEqualTo(existing.getId());
		verify(notificationRepository, never()).saveAndFlush(any());
	}

	@Test
	void rejectsInvalidCommandInputs() {
		CreateNotificationCommand invalid = new CreateNotificationCommand(
				null,
				null,
				NotificationType.GROUP_INVITATION,
				"   ",
				"",
				null,
				null,
				null,
				null
		);

		assertThatThrownBy(() -> service.createNotification(invalid))
				.isInstanceOf(ConstraintViolationException.class);
	}

	@Test
	void throwsNotFoundWhenMarkingAnotherUsersNotificationRead() {
		UUID userId = UUID.randomUUID();
		UUID notificationId = UUID.randomUUID();
		when(notificationRepository.findByIdAndRecipientUserId(notificationId, userId)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> service.markAsRead(userId, notificationId))
				.isInstanceOf(ResourceNotFoundException.class);
	}
}
