package com.circleup.report.service;

import com.circleup.report.dto.CreateReportRequest;
import com.circleup.report.dto.ModerationDecisionRequest;
import com.circleup.report.entity.Report;
import com.circleup.report.entity.ReportReason;
import com.circleup.report.entity.ReportStatus;
import com.circleup.report.entity.ReportTargetType;
import com.circleup.report.repository.ModerationActionRepository;
import com.circleup.report.repository.ReportRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ReportMetricsTest {

	@Test
	void recordsBoundedReportAndModerationCounters() {
		SimpleMeterRegistry registry = new SimpleMeterRegistry();
		ReportRepository reportRepo = mock(ReportRepository.class);
		ModerationActionRepository actionRepo = mock(ModerationActionRepository.class);
		ReportService service = new ReportService(reportRepo, actionRepo, registry);

		UUID reporter = UUID.randomUUID();
		UUID target = UUID.randomUUID();
		UUID admin = UUID.randomUUID();
		UUID reportId = UUID.randomUUID();
		Report saved = new Report(reportId, reporter, ReportTargetType.USER, target, ReportReason.SPAM, "spam", Instant.now());

		when(reportRepo.existsByActiveDedupKey(any())).thenReturn(false);
		when(reportRepo.saveAndFlush(any())).thenReturn(saved);
		when(reportRepo.findByIdForUpdate(reportId)).thenReturn(Optional.of(saved));
		when(reportRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
		when(actionRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
		when(actionRepo.findByReportIdOrderByCreatedAtAsc(reportId)).thenReturn(List.of());

		service.createReport(reporter, new CreateReportRequest(ReportTargetType.USER, target, ReportReason.SPAM, "spam"));
		service.startReview(admin, true, reportId);
		service.decideReport(admin, true, reportId, new ModerationDecisionRequest(ReportStatus.RESOLVED, "done"));

		assertEquals(1.0, registry.counter("circleup.report.created", "target_type", "USER").count());
		assertEquals(1.0, registry.counter("circleup.report.moderation.decisions", "action", "START_REVIEW").count());
		assertEquals(1.0, registry.counter("circleup.report.moderation.decisions", "action", "RESOLVE").count());
	}

	@Test
	@SuppressWarnings("unchecked")
	void recordsRateLimitOutcomeCounters() {
		SimpleMeterRegistry registry = new SimpleMeterRegistry();
		StringRedisTemplate redis = mock(StringRedisTemplate.class);
		when(redis.execute(any(RedisScript.class), anyList(), any(), any(), any(), any()))
				.thenReturn(1L)
				.thenReturn(0L)
				.thenThrow(new DataAccessResourceFailureException("down"));

		ReportRateLimiter limiter = new ReportRateLimiter(redis, true, 1, Duration.ofMinutes(1), "circleup:report:rate", Clock.systemUTC(), registry);

		limiter.checkAllowed(UUID.randomUUID());
		assertThrows(RateLimitExceededException.class, () -> limiter.checkAllowed(UUID.randomUUID()));
		assertThrows(RateLimiterUnavailableException.class, () -> limiter.checkAllowed(UUID.randomUUID()));

		assertEquals(1.0, registry.counter("circleup.report.rate_limit.checks", "outcome", "allowed").count());
		assertEquals(1.0, registry.counter("circleup.report.rate_limit.checks", "outcome", "rejected").count());
		assertEquals(1.0, registry.counter("circleup.report.rate_limit.checks", "outcome", "unavailable").count());
	}
}
