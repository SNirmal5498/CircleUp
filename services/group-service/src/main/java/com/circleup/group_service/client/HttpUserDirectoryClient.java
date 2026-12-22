package com.circleup.group_service.client;

import java.time.Duration;
import java.util.Objects;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import com.circleup.group_service.exception.UserServiceUnavailableException;
import com.circleup.group_service.security.CorrelationIdFilter;

import jakarta.servlet.http.HttpServletRequest;

/**
 * HTTP client verifying invitee existence via User Service ({@code GET /api/users/{userId}}).
 * Forwards only Authorization and X-Request-Id headers and fails closed on 5xx/timeouts.
 */
@Component
public class HttpUserDirectoryClient implements UserDirectoryClient {

    private static final Logger log = LoggerFactory.getLogger(HttpUserDirectoryClient.class);

    private final RestClient restClient;

    @Autowired
    public HttpUserDirectoryClient(
            @Value("${circleup.user-service.base-url:http://circleup-user:8081}") String baseUrl,
            @Value("${circleup.user-service.connect-timeout:2s}") Duration connectTimeout,
            @Value("${circleup.user-service.read-timeout:3s}") Duration readTimeout) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Math.toIntExact(connectTimeout.toMillis()));
        factory.setReadTimeout(Math.toIntExact(readTimeout.toMillis()));
        this.restClient = RestClient.builder()
                .baseUrl(trimTrailingSlash(baseUrl))
                .requestFactory(factory)
                .build();
    }

    HttpUserDirectoryClient(RestClient restClient) {
        this.restClient = Objects.requireNonNull(restClient, "restClient must not be null");
    }

    @Override
    public boolean userExists(String userId) {
        Objects.requireNonNull(userId, "userId must not be null");
        HttpServletRequest currentRequest = currentHttpRequest();
        String authorization = currentRequest != null ? currentRequest.getHeader(HttpHeaders.AUTHORIZATION) : null;
        String correlationId = CorrelationIdFilter.resolveFromRequest(currentRequest);

        try {
            restClient.get()
                    .uri("/api/users/{userId}", userId)
                    .headers(headers -> {
                        if (authorization != null && !authorization.isBlank()) {
                            headers.set(HttpHeaders.AUTHORIZATION, authorization);
                        }
                        if (correlationId != null && !correlationId.isBlank()) {
                            headers.set(CorrelationIdFilter.CORRELATION_HEADER, correlationId);
                        }
                    })
                    .retrieve()
                    .toBodilessEntity();
            return true;
        } catch (HttpClientErrorException.NotFound ex) {
            return false;
        } catch (RestClientResponseException ex) {
            log.warn("User Service invitee lookup returned HTTP {}", ex.getStatusCode().value());
            throw new UserServiceUnavailableException(
                    "Unable to verify invitee user at this time.", ex);
        } catch (RestClientException ex) {
            log.warn("User Service invitee lookup failed ({})", ex.getClass().getSimpleName());
            throw new UserServiceUnavailableException(
                    "Unable to verify invitee user at this time.", ex);
        }
    }

    private static HttpServletRequest currentHttpRequest() {
        RequestAttributes attrs = RequestContextHolder.getRequestAttributes();
        if (attrs instanceof ServletRequestAttributes servletAttrs) {
            return servletAttrs.getRequest();
        }
        return null;
    }

    private static String trimTrailingSlash(String url) {
        String trimmed = url.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }
}
