package com.circleup.auth.service;

import com.circleup.auth.config.RateLimitProperties;
import com.circleup.auth.model.AuthAuditEventType;
import com.circleup.auth.model.AuthAuditLog;
import com.circleup.auth.model.AuthAuditOutcome;
import com.circleup.auth.repository.AuthAuditLogRepository;
import com.circleup.auth.security.ClientIpResolver;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.mock.web.MockHttpServletRequest;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AuthAuditServiceUnitTest {

	@Test
	void sanitizesMetadataIpUserAgentAndDropsSensitiveKeys() {
		AuthAuditLogRepository repo = mock(AuthAuditLogRepository.class);
		RateLimitProperties rlProps = new RateLimitProperties();
		rlProps.setTrustForwardedHeaders(false);
		ClientIpResolver ipResolver = new ClientIpResolver(rlProps);
		AuthAuditService service = new AuthAuditService(repo, ipResolver);

		MockHttpServletRequest req = new MockHttpServletRequest();
		req.setRemoteAddr("198.51.100.10");
		req.addHeader("X-Forwarded-For", "203.0.113.99");
		req.addHeader("X-Request-Id", "audit-corr-123");
		req.addHeader("User-Agent", "TestAgent/1.0\r\nInjected" + "x".repeat(300));

		service.record(
				AuthAuditEventType.LOGIN_FAILURE,
				AuthAuditOutcome.FAILURE,
				null,
				req,
				Map.of(
						"endpoint", "login",
						"password", "SuperSecret123!",
						"refreshToken", "raw-token-value",
						"authorization", "Bearer secret-jwt",
						"tokenHash", "abc123"
				)
		);

		verify(repo).saveAndFlush(argThat((AuthAuditLog log) ->
				log.getUserId() == null
						&& log.getEventType() == AuthAuditEventType.LOGIN_FAILURE
						&& log.getOutcome() == AuthAuditOutcome.FAILURE
						&& "audit-corr-123".equals(log.getCorrelationId())
						&& "198.51.100.10".equals(log.getSourceIp())
						&& log.getUserAgent() != null
						&& log.getUserAgent().length() <= 255
						&& !log.getUserAgent().contains("\r")
						&& !log.getUserAgent().contains("\n")
						&& "endpoint=login".equals(log.getMetadata())
		));
	}

	@Test
	void auditPersistenceFailureNeverBreaksCallerFlow() {
		AuthAuditLogRepository repo = mock(AuthAuditLogRepository.class);
		when(repo.saveAndFlush(any(AuthAuditLog.class)))
				.thenThrow(new DataAccessResourceFailureException("DB write error"));
		AuthAuditService service = new AuthAuditService(repo, new ClientIpResolver(new RateLimitProperties()));

		assertThatCode(() -> service.record(
				AuthAuditEventType.LOGIN_SUCCESS,
				AuthAuditOutcome.SUCCESS,
				null,
				new MockHttpServletRequest()
		)).doesNotThrowAnyException();

		assertThat(AuthAuditService.sanitizeMetadata(Map.of("password", "secret"))).isNull();
	}
}
