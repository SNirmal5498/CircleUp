package com.circleup.report.service;

import com.circleup.report.dto.CreateReportRequest;
import com.circleup.report.dto.ModerationActionResponse;
import com.circleup.report.dto.ModerationDecisionRequest;
import com.circleup.report.dto.ReportResponse;
import com.circleup.report.entity.ModerationAction;
import com.circleup.report.entity.ModerationActionType;
import com.circleup.report.entity.Report;
import com.circleup.report.entity.ReportStatus;
import com.circleup.report.entity.ReportTargetType;
import com.circleup.report.repository.ModerationActionRepository;
import com.circleup.report.repository.ReportRepository;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * Core domain service for user/group reporting and audit-only admin moderation.
 * Decisions never automatically modify users or groups in other services.
 */
@Service
public class ReportService {

	private static final String METRIC_REPORTS_CREATED = "circleup.report.created";
	private static final String METRIC_MODERATION_DECISIONS = "circleup.report.moderation.decisions";

	private final ReportRepository reportRepository;
	private final ModerationActionRepository moderationActionRepository;
	private final MeterRegistry meterRegistry;

	public ReportService(
			ReportRepository reportRepository,
			ModerationActionRepository moderationActionRepository
	) {
		this(reportRepository, moderationActionRepository, (MeterRegistry) null);
	}

	@Autowired
	public ReportService(
			ReportRepository reportRepository,
			ModerationActionRepository moderationActionRepository,
			ObjectProvider<MeterRegistry> meterRegistryProvider
	) {
		this(reportRepository, moderationActionRepository,
				meterRegistryProvider != null ? meterRegistryProvider.getIfAvailable() : null);
	}

	ReportService(
			ReportRepository reportRepository,
			ModerationActionRepository moderationActionRepository,
			MeterRegistry meterRegistry
	) {
		this.reportRepository = reportRepository;
		this.moderationActionRepository = moderationActionRepository;
		this.meterRegistry = meterRegistry;
	}

	@Transactional
	public ReportResponse createReport(UUID reporterUserId, CreateReportRequest request) {
		if (request.targetType() == ReportTargetType.USER && reporterUserId.equals(request.targetId())) {
			throw new BadRequestException("You cannot submit a report against yourself.");
		}

		String dedupKey = Report.buildDedupKey(reporterUserId, request.targetType(), request.targetId());
		if (reportRepository.existsByActiveDedupKey(dedupKey)) {
			throw new ResourceConflictException("An open report for this target already exists.");
		}

		String normalizedDescription = trimToNull(request.description());
		Instant now = Instant.now();
		Report report = new Report(
				UUID.randomUUID(),
				reporterUserId,
				request.targetType(),
				request.targetId(),
				request.reason(),
				normalizedDescription,
				now
		);

		try {
			Report saved = reportRepository.saveAndFlush(report);
			if (meterRegistry != null) {
				meterRegistry.counter(METRIC_REPORTS_CREATED, "target_type", saved.getTargetType().name()).increment();
			}
			return ReportResponse.from(saved, Collections.emptyList());
		} catch (DataIntegrityViolationException ex) {
			throw new ResourceConflictException("An open report for this target already exists.");
		}
	}

	@Transactional(readOnly = true)
	public Page<ReportResponse> listMyReports(UUID reporterUserId, Pageable pageable) {
		return reportRepository.findByReporterUserIdOrderByCreatedAtDesc(reporterUserId, pageable)
				.map(report -> ReportResponse.from(report, Collections.emptyList()));
	}

	@Transactional(readOnly = true)
	public ReportResponse getReport(UUID actorUserId, boolean isAdmin, UUID reportId) {
		Report report = reportRepository.findById(reportId)
				.orElseThrow(() -> new ResourceNotFoundException("Report not found."));
		boolean isOwner = report.getReporterUserId().equals(actorUserId);
		if (!isOwner && !isAdmin) {
			throw new ReportAccessDeniedException("You do not have permission to view this report.");
		}
		List<ModerationActionResponse> actions = isAdmin
				? moderationActionRepository.findByReportIdOrderByCreatedAtAsc(reportId).stream()
						.map(ModerationActionResponse::from)
						.toList()
				: Collections.emptyList();
		return ReportResponse.from(report, actions);
	}

	@Transactional(readOnly = true)
	public Page<ReportResponse> listModerationQueue(
			boolean isAdmin,
			ReportStatus status,
			ReportTargetType targetType,
			Pageable pageable
	) {
		requireAdmin(isAdmin);
		return reportRepository.findModerationQueue(status, targetType, pageable)
				.map(report -> ReportResponse.from(report, Collections.emptyList()));
	}

	@Transactional
	public ReportResponse startReview(UUID adminUserId, boolean isAdmin, UUID reportId) {
		requireAdmin(isAdmin);
		Report report = reportRepository.findByIdForUpdate(reportId)
				.orElseThrow(() -> new ResourceNotFoundException("Report not found."));

		if (report.getStatus() != ReportStatus.PENDING) {
			throw new ResourceConflictException("Only PENDING reports can move to UNDER_REVIEW.");
		}

		Instant now = Instant.now();
		ReportStatus previous = report.getStatus();
		report.startReview(adminUserId, now);
		Report saved = reportRepository.save(report);

		moderationActionRepository.save(new ModerationAction(
				UUID.randomUUID(),
				saved.getId(),
				adminUserId,
				ModerationActionType.START_REVIEW,
				previous,
				ReportStatus.UNDER_REVIEW,
				null,
				now
		));
		recordModerationAction(ModerationActionType.START_REVIEW);

		return toAdminResponse(saved);
	}

	@Transactional
	public ReportResponse decideReport(
			UUID adminUserId,
			boolean isAdmin,
			UUID reportId,
			ModerationDecisionRequest request
	) {
		requireAdmin(isAdmin);
		ReportStatus decision = request.decision();
		if (decision != ReportStatus.RESOLVED && decision != ReportStatus.REJECTED) {
			throw new BadRequestException("Decision must be RESOLVED or REJECTED.");
		}
		String note = request.resolutionNote() != null ? request.resolutionNote().trim() : "";
		if (note.isEmpty()) {
			throw new BadRequestException("resolutionNote is required.");
		}

		Report report = reportRepository.findByIdForUpdate(reportId)
				.orElseThrow(() -> new ResourceNotFoundException("Report not found."));

		if (report.getStatus().isTerminal()) {
			throw new ResourceConflictException("This report has already been finalized.");
		}

		Instant now = Instant.now();
		ReportStatus previous = report.getStatus();
		report.decide(adminUserId, decision, note, now);
		Report saved = reportRepository.save(report);

		ModerationActionType actionType = decision == ReportStatus.RESOLVED
				? ModerationActionType.RESOLVE
				: ModerationActionType.REJECT;
		moderationActionRepository.save(new ModerationAction(
				UUID.randomUUID(),
				saved.getId(),
				adminUserId,
				actionType,
				previous,
				decision,
				note,
				now
		));
		recordModerationAction(actionType);

		return toAdminResponse(saved);
	}

	private void recordModerationAction(ModerationActionType actionType) {
		if (meterRegistry != null) {
			meterRegistry.counter(METRIC_MODERATION_DECISIONS, "action", actionType.name()).increment();
		}
	}

	private ReportResponse toAdminResponse(Report report) {
		List<ModerationActionResponse> actions = moderationActionRepository
				.findByReportIdOrderByCreatedAtAsc(report.getId()).stream()
				.map(ModerationActionResponse::from)
				.toList();
		return ReportResponse.from(report, actions);
	}

	private static void requireAdmin(boolean isAdmin) {
		if (!isAdmin) {
			throw new ReportAccessDeniedException("Administrator privileges are required.");
		}
	}

	private static String trimToNull(String value) {
		if (value == null) {
			return null;
		}
		String trimmed = value.trim();
		return trimmed.isEmpty() ? null : trimmed;
	}
}
