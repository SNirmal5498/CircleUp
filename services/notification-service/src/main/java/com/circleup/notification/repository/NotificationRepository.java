package com.circleup.notification.repository;

import com.circleup.notification.entity.Notification;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface NotificationRepository extends JpaRepository<Notification, UUID> {

	Page<Notification> findByRecipientUserIdOrderByCreatedAtDesc(UUID recipientUserId, Pageable pageable);

	Page<Notification> findByRecipientUserIdAndReadFalseOrderByCreatedAtDesc(UUID recipientUserId, Pageable pageable);

	Optional<Notification> findByIdAndRecipientUserId(UUID id, UUID recipientUserId);

	Optional<Notification> findByDedupKey(String dedupKey);

	long countByRecipientUserIdAndReadFalse(UUID recipientUserId);

	@Modifying(clearAutomatically = true, flushAutomatically = true)
	@Query("UPDATE Notification n SET n.read = true, n.readAt = :readAt WHERE n.recipientUserId = :recipientUserId AND n.read = false")
	int markAllReadByRecipientUserId(@Param("recipientUserId") UUID recipientUserId, @Param("readAt") Instant readAt);
}
