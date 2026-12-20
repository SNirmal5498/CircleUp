package com.circleup.auth.security;

import com.circleup.auth.config.RateLimitProperties;
import com.circleup.auth.exception.ApiErrorResponseFactory;
import com.circleup.auth.exception.RateLimitServiceUnavailableException;
import com.circleup.auth.model.AuthAuditEventType;
import com.circleup.auth.model.AuthAuditOutcome;
import com.circleup.auth.service.AuthAuditService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Map;

/**
 * Enforces per-IP distributed sliding-window rate limits on public login and registration endpoints.
 */
@Component
public class AuthRateLimitFilter extends OncePerRequestFilter {

	public static final String RATE_LIMIT_EXCEEDED_CODE = "RATE_LIMIT_EXCEEDED";
	private static final String LOGIN_PATH = "/api/auth/login";
	private static final String REGISTER_PATH = "/api/auth/register";
	private static final String REFRESH_PATH = "/api/auth/refresh";
	private static final String RESEND_VERIFICATION_PATH = "/api/auth/resend-verification";
	private static final String FORGOT_PASSWORD_PATH = "/api/auth/forgot-password";
	private static final String VERIFY_EMAIL_PATH = "/api/auth/verify-email";
	private static final String RESET_PASSWORD_PATH = "/api/auth/reset-password";
	private static final String CHANGE_PASSWORD_PATH = "/api/auth/change-password";
	private static final String ADMIN_PATH_PREFIX = "/api/admin";
	private static final String TOO_MANY_REQUESTS_MESSAGE = "Too many requests. Please try again later.";
	private static final Logger log = LoggerFactory.getLogger(AuthRateLimitFilter.class);

	private final RateLimitProperties properties;
	private final RateLimiter rateLimiter;
	private final ClientIpResolver clientIpResolver;
	private final ApiErrorResponseFactory errorResponseFactory;
	private final AuthAuditService auditService;

	public AuthRateLimitFilter(
			RateLimitProperties properties,
			RateLimiter rateLimiter,
			ClientIpResolver clientIpResolver,
			ApiErrorResponseFactory errorResponseFactory,
			AuthAuditService auditService
	) {
		this.properties = properties;
		this.rateLimiter = rateLimiter;
		this.clientIpResolver = clientIpResolver;
		this.errorResponseFactory = errorResponseFactory;
		this.auditService = auditService;
	}

	@Override
	protected void doFilterInternal(
			HttpServletRequest request,
			HttpServletResponse response,
			FilterChain filterChain
	) throws ServletException, IOException {
		if (!properties.isEnabled()) {
			filterChain.doFilter(request, response);
			return;
		}

		String path = request.getRequestURI();
		boolean isPost = HttpMethod.POST.matches(request.getMethod());
		RateLimitProperties.EndpointLimit endpointLimit;
		String bucketPrefix;

		if (path != null && (ADMIN_PATH_PREFIX.equals(path) || path.startsWith(ADMIN_PATH_PREFIX + "/"))) {
			endpointLimit = properties.getAdmin();
			bucketPrefix = "admin";
		} else if (!isPost) {
			filterChain.doFilter(request, response);
			return;
		} else if (LOGIN_PATH.equals(path)) {
			endpointLimit = properties.getLogin();
			bucketPrefix = "login";
		} else if (REGISTER_PATH.equals(path)) {
			endpointLimit = properties.getRegister();
			bucketPrefix = "register";
		} else if (REFRESH_PATH.equals(path)) {
			endpointLimit = properties.getRefresh();
			bucketPrefix = "refresh";
		} else if (RESEND_VERIFICATION_PATH.equals(path)) {
			endpointLimit = properties.getResendVerification();
			bucketPrefix = "resend-verification";
		} else if (FORGOT_PASSWORD_PATH.equals(path)) {
			endpointLimit = properties.getForgotPassword();
			bucketPrefix = "forgot-password";
		} else if (VERIFY_EMAIL_PATH.equals(path)) {
			endpointLimit = properties.getVerifyEmail();
			bucketPrefix = "verify-email";
		} else if (RESET_PASSWORD_PATH.equals(path)) {
			endpointLimit = properties.getResetPassword();
			bucketPrefix = "reset-password";
		} else if (CHANGE_PASSWORD_PATH.equals(path)) {
			endpointLimit = properties.getChangePassword();
			bucketPrefix = "change-password";
		} else {
			filterChain.doFilter(request, response);
			return;
		}

		String clientIp = clientIpResolver.resolve(request);
		RateLimiter.RateLimitDecision decision;
		try {
			decision = rateLimiter.tryAcquire(
					bucketPrefix,
					clientIp,
					endpointLimit.getMaxRequests(),
					endpointLimit.getWindow()
			);
		} catch (RateLimitServiceUnavailableException ex) {
			response.setHeader(HttpHeaders.RETRY_AFTER, String.valueOf(ex.getRetryAfterSeconds()));
			errorResponseFactory.writeServletResponse(
					response,
					request,
					HttpStatus.SERVICE_UNAVAILABLE,
					RateLimitServiceUnavailableException.ERROR_CODE,
					ex.getMessage()
			);
			return;
		}

		if (!decision.allowed()) {
			log.warn("Rate limit exceeded on endpoint={} clientIpHash={} retryAfterSeconds={}",
					bucketPrefix, RateLimitSupport.ipLogHash(clientIp), decision.retryAfterSeconds());
			auditService.record(
					AuthAuditEventType.RATE_LIMIT_EXCEEDED,
					AuthAuditOutcome.FAILURE,
					null,
					request,
					Map.of("endpoint", bucketPrefix)
			);
			response.setHeader(HttpHeaders.RETRY_AFTER, String.valueOf(decision.retryAfterSeconds()));
			errorResponseFactory.writeServletResponse(
					response,
					request,
					HttpStatus.TOO_MANY_REQUESTS,
					RATE_LIMIT_EXCEEDED_CODE,
					TOO_MANY_REQUESTS_MESSAGE
			);
			return;
		}

		filterChain.doFilter(request, response);
	}
}
