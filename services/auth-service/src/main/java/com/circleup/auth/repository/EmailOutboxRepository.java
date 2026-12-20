package com.circleup.auth.repository;

import com.circleup.auth.model.EmailOutboxMessage;
import com.circleup.auth.model.EmailOutboxStatus;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface EmailOutboxRepository extends JpaRepository<EmailOutboxMessage, UUID> {

	@Query("""
			SELECT m.id
			FROM EmailOutboxMessage m
			WHERE m.status = :status
			  AND m.nextAttemptAt <= :now
			ORDER BY m.nextAttemptAt ASC, m.createdAt ASC
			""")
	List<UUID> findReadyMessageIds(
			@Param("status") EmailOutboxStatus status,
			@Param("now") Instant now,
			Pageable pageable
	);

	@Modifying(clearAutomatically = true, flushAutomatically = true)
	@Query("""
			UPDATE EmailOutboxMessage m
			SET m.status = :processing,
			    m.claimToken = :claimToken,
			    m.lockedUntil = :lockedUntil,
			    m.updatedAt = :now
			WHERE m.id = :id
			  AND m.status = :pending
			  AND m.nextAttemptAt <= :now
			""")
	int claimMessage(
			@Param("id") UUID id,
			@Param("pending") EmailOutboxStatus pending,
			@Param("processing") EmailOutboxStatus processing,
			@Param("claimToken") String claimToken,
			@Param("lockedUntil") Instant lockedUntil,
			@Param("now") Instant now
	);

	@Modifying(clearAutomatically = true, flushAutomatically = true)
	@Query("""
			UPDATE EmailOutboxMessage m
			SET m.status = :pending,
			    m.claimToken = NULL,
			    m.lockedUntil = NULL,
			    m.nextAttemptAt = :now,
			    m.updatedAt = :now
			WHERE m.status = :processing
			  AND m.lockedUntil IS NOT NULL
			  AND m.lockedUntil <= :now
			""")
	int recoverStaleLocks(
			@Param("processing") EmailOutboxStatus processing,
			@Param("pending") EmailOutboxStatus pending,
			@Param("now") Instant now
	);

	@Modifying(clearAutomatically = true, flushAutomatically = true)
	@Query("""
			UPDATE EmailOutboxMessage m
			SET m.status = :sent,
			    m.sentAt = :now,
			    m.encryptedPayload = NULL,
			    m.lockedUntil = NULL,
			    m.claimToken = NULL,
			    m.lastErrorCode = NULL,
			    m.updatedAt = :now
			WHERE m.id = :id
			  AND m.status = :processing
			  AND m.claimToken = :claimToken
			""")
	int markSentIfOwned(
			@Param("id") UUID id,
			@Param("processing") EmailOutboxStatus processing,
			@Param("claimToken") String claimToken,
			@Param("sent") EmailOutboxStatus sent,
			@Param("now") Instant now
	);

	@Modifying(clearAutomatically = true, flushAutomatically = true)
	@Query("""
			UPDATE EmailOutboxMessage m
			SET m.attemptCount = m.attemptCount + 1,
			    m.status = :pending,
			    m.lastErrorCode = :errorCode,
			    m.nextAttemptAt = :nextAttemptAt,
			    m.lockedUntil = NULL,
			    m.claimToken = NULL,
			    m.updatedAt = :now
			WHERE m.id = :id
			  AND m.status = :processing
			  AND m.claimToken = :claimToken
			""")
	int markRetryIfOwned(
			@Param("id") UUID id,
			@Param("processing") EmailOutboxStatus processing,
			@Param("claimToken") String claimToken,
			@Param("pending") EmailOutboxStatus pending,
			@Param("errorCode") String errorCode,
			@Param("nextAttemptAt") Instant nextAttemptAt,
			@Param("now") Instant now
	);

	@Modifying(clearAutomatically = true, flushAutomatically = true)
	@Query("""
			UPDATE EmailOutboxMessage m
			SET m.attemptCount = m.attemptCount + 1,
			    m.status = :deadLetter,
			    m.lastErrorCode = :errorCode,
			    m.encryptedPayload = NULL,
			    m.lockedUntil = NULL,
			    m.claimToken = NULL,
			    m.updatedAt = :now
			WHERE m.id = :id
			  AND m.status = :processing
			  AND m.claimToken = :claimToken
			""")
	int markDeadLetterIfOwned(
			@Param("id") UUID id,
			@Param("processing") EmailOutboxStatus processing,
			@Param("claimToken") String claimToken,
			@Param("deadLetter") EmailOutboxStatus deadLetter,
			@Param("errorCode") String errorCode,
			@Param("now") Instant now
	);

	@Modifying(clearAutomatically = true, flushAutomatically = true)
	@Query("""
			UPDATE EmailOutboxMessage m
			SET m.status = :deadLetter,
			    m.lastErrorCode = :errorCode,
			    m.encryptedPayload = NULL,
			    m.lockedUntil = NULL,
			    m.claimToken = NULL,
			    m.updatedAt = :now
			WHERE m.id = :id
			  AND m.status = :processing
			  AND m.claimToken = :claimToken
			""")
	int markExpiredIfOwned(
			@Param("id") UUID id,
			@Param("processing") EmailOutboxStatus processing,
			@Param("claimToken") String claimToken,
			@Param("deadLetter") EmailOutboxStatus deadLetter,
			@Param("errorCode") String errorCode,
			@Param("now") Instant now
	);

	@Modifying(clearAutomatically = true, flushAutomatically = true)
	@Query("""
			DELETE FROM EmailOutboxMessage m
			WHERE m.status = :status
			  AND m.updatedAt < :cutoff
			""")
	int deleteTerminalMessagesOlderThan(
			@Param("status") EmailOutboxStatus status,
			@Param("cutoff") Instant cutoff
	);

	long countByStatus(EmailOutboxStatus status);
}
