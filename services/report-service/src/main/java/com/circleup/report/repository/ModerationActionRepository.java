package com.circleup.report.repository;

import com.circleup.report.entity.ModerationAction;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ModerationActionRepository extends JpaRepository<ModerationAction, UUID> {

	List<ModerationAction> findByReportIdOrderByCreatedAtAsc(UUID reportId);
}
