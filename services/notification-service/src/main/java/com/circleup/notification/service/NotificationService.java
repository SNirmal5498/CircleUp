package com.circleup.notification.service;

import com.circleup.notification.dto.CreateNotificationCommand;
import com.circleup.notification.dto.NotificationPreferenceResponse;
import com.circleup.notification.dto.NotificationResponse;
import com.circleup.notification.dto.PageResponse;
import com.circleup.notification.dto.UnreadCountResponse;
import com.circleup.notification.dto.UpdateNotificationPreferencesRequest;
import com.circleup.notification.entity.Notification;
import com.circleup.notification.entity.NotificationPreference;
import com.circleup.notification.repository.NotificationPreferenceRepository;
import com.circleup.notification.repository.NotificationRepository;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Service
public class NotificationService {

	private static final Logger log = LoggerFactory.getLogger(NotificationService.class);

	private final NotificationRepository notificationRepository;
	private final NotificationPreferenceRepository preferenceRepository;
	private final Validator validator;
	private final Clock clock;
	private final TransactionTemplate requiresNewTx;

	@Autowired
	public NotificationService(
			NotificationRepository notificationRepository,
			NotificationPreferenceRepository preferenceRepository,
			Validator validator,
			PlatformTransactionManager transactionManager
	) {
		this(notificationRepository, preferenceRepository, validator, transactionManager, Clock.systemUTC());
	}

	NotificationService(
			NotificationRepository notificationRepository,
			NotificationPreferenceRepository preferenceRepository,
			Validator validator,
			Clock clock
	) {
		this(notificationRepository, preferenceRepository, validator, null, clock);
	}

	private NotificationService(
			NotificationRepository notificationRepository,
			NotificationPreferenceRepository preferenceRepository,
			Validator validator,
			PlatformTransactionManager transactionManager,
			Clock clock
	) {
		this.notificationRepository = notificationRepository;
		this.preferenceRepository = preferenceRepository;
		this.validator = validator;
		this.clock = clock;
		if (transactionManager != null) {
			this.requiresNewTx = new TransactionTemplate(transactionManager);
			this.requiresNewTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
		} else {
			this.requiresNewTx = null;
		}
	}

	@Transactional(readOnly = true)
	public PageResponse<NotificationResponse> listNotifications(
			UUID recipientUserId,
			boolean unreadOnly,
			Pageable pageable
	) {
		Page<Notification> page = unreadOnly
				? notificationRepository.findByRecipientUserIdAndReadFalseOrderByCreatedAtDesc(recipientUserId, pageable)
				: notificationRepository.findByRecipientUserIdOrderByCreatedAtDesc(recipientUserId, pageable);
		return PageResponse.from(page.map(NotificationResponse::from));
	}

	@Transactional(readOnly = true)
	public UnreadCountResponse getUnreadCount(UUID recipientUserId) {
		return new UnreadCountResponse(notificationRepository.countByRecipientUserIdAndReadFalse(recipientUserId));
	}

	@Transactional
	public NotificationResponse markAsRead(UUID recipientUserId, UUID notificationId) {
		Notification notification = notificationRepository
				.findByIdAndRecipientUserId(notificationId, recipientUserId)
				.orElseThrow(() -> new ResourceNotFoundException("Notification not found."));
		notification.markAsRead(Instant.now(clock));
		return NotificationResponse.from(notificationRepository.save(notification));
	}

	@Transactional
	public Map<String, Integer> markAllAsRead(UUID recipientUserId) {
		int updated = notificationRepository.markAllReadByRecipientUserId(recipientUserId, Instant.now(clock));
		return Map.of("updatedCount", updated);
	}

	@Transactional(readOnly = true)
	public NotificationPreferenceResponse getPreferences(UUID userId) {
		NotificationPreference pref = preferenceRepository.findById(userId)
				.orElseGet(() -> new NotificationPreference(userId, Instant.now(clock)));
		return NotificationPreferenceResponse.from(pref);
	}

	@Transactional
	public NotificationPreferenceResponse updatePreferences(
			UUID userId,
			UpdateNotificationPreferencesRequest request
	) {
		Instant now = Instant.now(clock);
		NotificationPreference pref = preferenceRepository.findById(userId)
				.orElseGet(() -> new NotificationPreference(userId, now));
		pref.update(
				Boolean.TRUE.equals(request.inAppEnabled()),
				Boolean.TRUE.equals(request.groupEventsEnabled()),
				Boolean.TRUE.equals(request.expenseEventsEnabled()),
				Boolean.TRUE.equals(request.callEventsEnabled()),
				Boolean.TRUE.equals(request.reportEventsEnabled()),
				now
		);
		return NotificationPreferenceResponse.from(preferenceRepository.save(pref));
	}

	/**
	 * Internal idempotent notification creation method.
	 * Returns empty when the recipient's notification preferences suppress this event category.
	 * Concurrent duplicates sharing the same non-null dedupKey are resolved safely via the
	 * database UNIQUE constraint using an isolated REQUIRES_NEW transaction so that a losing
	 * insert rolls back cleanly before re-reading the winning row.
	 */
	public Optional<NotificationResponse> createNotification(CreateNotificationCommand command) {
		Set<ConstraintViolation<CreateNotificationCommand>> violations = validator.validate(command);
		if (!violations.isEmpty()) {
			throw new ConstraintViolationException(violations);
		}

		String normalizedDedupKey = normalizeOptional(command.dedupKey());
		if (normalizedDedupKey != null) {
			Optional<Notification> existing = notificationRepository.findByDedupKey(normalizedDedupKey);
			if (existing.isPresent()) {
				return existing.map(NotificationResponse::from);
			}
		}

		Instant now = Instant.now(clock);
		NotificationPreference pref = preferenceRepository.findById(command.recipientUserId())
				.orElseGet(() -> new NotificationPreference(command.recipientUserId(), now));
		if (!pref.allows(command.type())) {
			log.debug("Notification suppressed by recipient preference (type={})", command.type());
			return Optional.empty();
		}

		Notification notification = new Notification(
				UUID.randomUUID(),
				command.recipientUserId(),
				command.actorUserId(),
				command.type(),
				command.title().trim(),
				command.body().trim(),
				command.referenceType(),
				command.referenceId(),
				command.groupId(),
				normalizedDedupKey,
				now
		);

		try {
			Notification saved = requiresNewTx != null
					? requiresNewTx.execute(status -> notificationRepository.saveAndFlush(notification))
					: notificationRepository.saveAndFlush(notification);
			return Optional.ofNullable(saved).map(NotificationResponse::from);
		} catch (DataIntegrityViolationException ex) {
			if (normalizedDedupKey != null) {
				Optional<Notification> existing = notificationRepository.findByDedupKey(normalizedDedupKey);
				if (existing.isPresent()) {
					return existing.map(NotificationResponse::from);
				}
			}
			throw ex;
		}
	}

	private static String normalizeOptional(String value) {
		if (value == null) {
			return null;
		}
		String trimmed = value.trim();
		return trimmed.isEmpty() ? null : trimmed;
	}
}
