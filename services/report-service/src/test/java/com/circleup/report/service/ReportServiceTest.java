package com.circleup.report.service;

import com.circleup.report.dto.CreateReportRequest;
import com.circleup.report.dto.ModerationDecisionRequest;
import com.circleup.report.dto.ReportResponse;
import com.circleup.report.entity.ModerationAction;
import com.circleup.report.entity.ModerationActionType;
import com.circleup.report.entity.Report;
import com.circleup.report.entity.ReportReason;
import com.circleup.report.entity.ReportStatus;
import com.circleup.report.entity.ReportTargetType;
import com.circleup.report.repository.ModerationActionRepository;
import com.circleup.report.repository.ReportRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ReportServiceTest {

	private ReportRepository reportRepository;
	private ModerationActionRepository moderationActionRepository;
	private ReportService reportService;

	private final UUID reporterId = UUID.randomUUID();
	private final UUID otherUserId = UUID.randomUUID();
	private final UUID targetId = UUID.randomUUID();
	private final UUID adminId = UUID.randomUUID();

	@BeforeEach
	void setUp() {
		reportRepository = mock(ReportRepository.class);
		moderationActionRepository = mock(ModerationActionRepository.class);
		reportService = new ReportService(reportRepository, moderationActionRepository);
	}

	@Test
	void createReportPersistsPendingReportWithDedupKey() {
		when(reportRepository.existsByActiveDedupKey(any())).thenReturn(false);
		when(reportRepository.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));

		ReportResponse resp = reportService.createReport(
				reporterId,
				new CreateReportRequest(ReportTargetType.GROUP, targetId, ReportReason.SPAM, "  Repeated spam links  ")
		);

		assertEquals(ReportStatus.PENDING, resp.status());
		assertEquals(reporterId, resp.reporterUserId());
		assertEquals("Repeated spam links", resp.description());
		assertEquals(0, resp.moderationActions().size());
	}

	@Test
	void createReportRejectsSelfReportAndDuplicateOpenReports() {
		assertThrows(BadRequestException.class, () -> reportService.createReport(
				reporterId,
				new CreateReportRequest(ReportTargetType.USER, reporterId, ReportReason.HARASSMENT, "self")
		));
		verify(reportRepository, never()).saveAndFlush(any());

		when(reportRepository.existsByActiveDedupKey(any())).thenReturn(true);
		assertThrows(ResourceConflictException.class, () -> reportService.createReport(
				reporterId,
				new CreateReportRequest(ReportTargetType.USER, targetId, ReportReason.HARASSMENT, "dup")
		));

		when(reportRepository.existsByActiveDedupKey(any())).thenReturn(false);
		when(reportRepository.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("uk_reports_active_dedup_key"));
		assertThrows(ResourceConflictException.class, () -> reportService.createReport(
				reporterId,
				new CreateReportRequest(ReportTargetType.USER, targetId, ReportReason.HARASSMENT, "race")
		));
	}

	@Test
	void getReportEnforcesOwnerOrAdminAndHidesActionsFromNonAdmin() {
		UUID reportId = UUID.randomUUID();
		Report report = new Report(reportId, reporterId, ReportTargetType.USER, targetId, ReportReason.SPAM, "desc", Instant.now());
		ModerationAction action = new ModerationAction(
				UUID.randomUUID(), reportId, adminId, ModerationActionType.START_REVIEW,
				ReportStatus.PENDING, ReportStatus.UNDER_REVIEW, null, Instant.now()
		);
		when(reportRepository.findById(reportId)).thenReturn(Optional.of(report));
		when(moderationActionRepository.findByReportIdOrderByCreatedAtAsc(reportId)).thenReturn(List.of(action));

		assertThrows(ReportAccessDeniedException.class, () -> reportService.getReport(otherUserId, false, reportId));

		ReportResponse ownerView = reportService.getReport(reporterId, false, reportId);
		assertEquals(0, ownerView.moderationActions().size());

		ReportResponse adminView = reportService.getReport(adminId, true, reportId);
		assertEquals(1, adminView.moderationActions().size());
	}

	@Test
	void moderationLifecycleTransitionsAndProtectsTerminalStates() {
		UUID reportId = UUID.randomUUID();
		Report report = new Report(reportId, reporterId, ReportTargetType.USER, targetId, ReportReason.SCAM_FRAUD, "scam", Instant.now());
		when(reportRepository.findByIdForUpdate(reportId)).thenReturn(Optional.of(report));
		when(reportRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
		when(moderationActionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
		when(moderationActionRepository.findByReportIdOrderByCreatedAtAsc(reportId)).thenReturn(List.of());

		assertThrows(ReportAccessDeniedException.class, () -> reportService.startReview(reporterId, false, reportId));
		assertThrows(ReportAccessDeniedException.class, () -> reportService.decideReport(
				reporterId, false, reportId, new ModerationDecisionRequest(ReportStatus.RESOLVED, "nope")
		));

		ReportResponse reviewing = reportService.startReview(adminId, true, reportId);
		assertEquals(ReportStatus.UNDER_REVIEW, reviewing.status());
		assertEquals(adminId, reviewing.assignedAdminId());
		assertNotNull(report.getActiveDedupKey());

		// Second startReview rejected
		assertThrows(ResourceConflictException.class, () -> reportService.startReview(adminId, true, reportId));

		// Invalid decision status rejected
		assertThrows(BadRequestException.class, () -> reportService.decideReport(
				adminId, true, reportId, new ModerationDecisionRequest(ReportStatus.PENDING, "bad")
		));

		ReportResponse resolved = reportService.decideReport(
				adminId, true, reportId, new ModerationDecisionRequest(ReportStatus.RESOLVED, "Verified and logged.")
		);
		assertEquals(ReportStatus.RESOLVED, resolved.status());
		assertEquals(adminId, resolved.resolvedByUserId());
		assertNotNull(resolved.resolvedAt());
		assertNull(report.getActiveDedupKey());

		// Terminal state rejects further decision
		assertThrows(ResourceConflictException.class, () -> reportService.decideReport(
				adminId, true, reportId, new ModerationDecisionRequest(ReportStatus.REJECTED, "too late")
		));
	}

	@Test
	void permitsDirectTerminalDecisionsFromPendingPerCurrentPolicy() {
		UUID resolveId = UUID.randomUUID();
		Report toResolve = new Report(resolveId, reporterId, ReportTargetType.USER, targetId, ReportReason.SPAM, "obvious spam", Instant.now());
		when(reportRepository.findByIdForUpdate(resolveId)).thenReturn(Optional.of(toResolve));
		when(reportRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
		when(moderationActionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
		when(moderationActionRepository.findByReportIdOrderByCreatedAtAsc(resolveId)).thenReturn(List.of());

		ReportResponse resolved = reportService.decideReport(
				adminId, true, resolveId, new ModerationDecisionRequest(ReportStatus.RESOLVED, "Direct resolve.")
		);
		assertEquals(ReportStatus.RESOLVED, resolved.status());
		assertNull(toResolve.getActiveDedupKey());

		UUID rejectId = UUID.randomUUID();
		Report toReject = new Report(rejectId, reporterId, ReportTargetType.GROUP, targetId, ReportReason.OTHER, "invalid", Instant.now());
		when(reportRepository.findByIdForUpdate(rejectId)).thenReturn(Optional.of(toReject));
		when(moderationActionRepository.findByReportIdOrderByCreatedAtAsc(rejectId)).thenReturn(List.of());

		ReportResponse rejected = reportService.decideReport(
				adminId, true, rejectId, new ModerationDecisionRequest(ReportStatus.REJECTED, "Direct reject.")
		);
		assertEquals(ReportStatus.REJECTED, rejected.status());
		assertNull(toReject.getActiveDedupKey());
	}
}
