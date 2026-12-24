package com.circleup.report.controller;

import com.circleup.report.dto.CreateReportRequest;
import com.circleup.report.dto.ModerationDecisionRequest;
import com.circleup.report.dto.PageResponse;
import com.circleup.report.dto.ReportResponse;
import com.circleup.report.entity.ReportStatus;
import com.circleup.report.entity.ReportTargetType;
import com.circleup.report.service.ReportRateLimiter;
import com.circleup.report.service.ReportService;
import jakarta.validation.Valid;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/reports")
public class ReportController {

	private static final int MAX_PAGE_SIZE = 100;

	private final ReportService reportService;
	private final ReportRateLimiter reportRateLimiter;

	public ReportController(ReportService reportService, ReportRateLimiter reportRateLimiter) {
		this.reportService = reportService;
		this.reportRateLimiter = reportRateLimiter;
	}

	@PostMapping
	public ResponseEntity<ReportResponse> createReport(
			@Valid @RequestBody CreateReportRequest request,
			Authentication authentication
	) {
		UUID actorId = UUID.fromString(authentication.getName());
		reportRateLimiter.checkAllowed(actorId);
		return ResponseEntity.status(HttpStatus.CREATED).body(reportService.createReport(actorId, request));
	}

	@GetMapping("/me")
	public ResponseEntity<PageResponse<ReportResponse>> listMyReports(
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size,
			Authentication authentication
	) {
		UUID actorId = UUID.fromString(authentication.getName());
		return ResponseEntity.ok(PageResponse.from(reportService.listMyReports(actorId, clampPageable(page, size))));
	}

	@GetMapping("/{reportId}")
	public ResponseEntity<ReportResponse> getReport(
			@PathVariable UUID reportId,
			Authentication authentication
	) {
		UUID actorId = UUID.fromString(authentication.getName());
		return ResponseEntity.ok(reportService.getReport(actorId, isAdmin(authentication), reportId));
	}

	@GetMapping
	@PreAuthorize("hasRole('ADMIN')")
	public ResponseEntity<PageResponse<ReportResponse>> listModerationQueue(
			@RequestParam(required = false) ReportStatus status,
			@RequestParam(required = false) ReportTargetType targetType,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size,
			Authentication authentication
	) {
		return ResponseEntity.ok(
				PageResponse.from(
						reportService.listModerationQueue(isAdmin(authentication), status, targetType, clampPageable(page, size))
				)
		);
	}

	@PostMapping("/{reportId}/review")
	@PreAuthorize("hasRole('ADMIN')")
	public ResponseEntity<ReportResponse> startReview(
			@PathVariable UUID reportId,
			Authentication authentication
	) {
		UUID actorId = UUID.fromString(authentication.getName());
		return ResponseEntity.ok(reportService.startReview(actorId, isAdmin(authentication), reportId));
	}

	@PostMapping("/{reportId}/decision")
	@PreAuthorize("hasRole('ADMIN')")
	public ResponseEntity<ReportResponse> decideReport(
			@PathVariable UUID reportId,
			@Valid @RequestBody ModerationDecisionRequest request,
			Authentication authentication
	) {
		UUID actorId = UUID.fromString(authentication.getName());
		return ResponseEntity.ok(reportService.decideReport(actorId, isAdmin(authentication), reportId, request));
	}

	private static boolean isAdmin(Authentication authentication) {
		return authentication.getAuthorities().stream()
				.anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
	}

	private static Pageable clampPageable(int page, int size) {
		int safePage = Math.max(0, page);
		int safeSize = Math.min(Math.max(1, size), MAX_PAGE_SIZE);
		return PageRequest.of(safePage, safeSize);
	}
}
