package com.circleup.report.repository;

import com.circleup.report.entity.Report;
import com.circleup.report.entity.ReportStatus;
import com.circleup.report.entity.ReportTargetType;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface ReportRepository extends JpaRepository<Report, UUID> {

	Page<Report> findByReporterUserIdOrderByCreatedAtDesc(UUID reporterUserId, Pageable pageable);

	boolean existsByActiveDedupKey(String activeDedupKey);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("SELECT r FROM Report r WHERE r.id = :id")
	Optional<Report> findByIdForUpdate(@Param("id") UUID id);

	@Query("""
			SELECT r FROM Report r
			WHERE (:status IS NULL OR r.status = :status)
			  AND (:targetType IS NULL OR r.targetType = :targetType)
			ORDER BY r.createdAt DESC
			""")
	Page<Report> findModerationQueue(
			@Param("status") ReportStatus status,
			@Param("targetType") ReportTargetType targetType,
			Pageable pageable
	);
}
