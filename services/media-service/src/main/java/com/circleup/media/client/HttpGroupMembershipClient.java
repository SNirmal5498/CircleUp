package com.circleup.media.client;

import com.circleup.media.config.GroupServiceProperties;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Production HTTP client verifying group membership against Agent 2's Group Service
 * ({@code GET /api/groups/{groupId}} returning {@code GroupResponseDTO} with {@code members}).
 * Forwards only the caller's Authorization header and X-Request-Id correlation ID.
 * Fails closed on 5xx, timeouts, network errors, or incomplete payloads.
 */
@Component
@Profile("!local-dev")
@ConditionalOnProperty(name = "circleup.group-service.transport", havingValue = "rest", matchIfMissing = true)
@EnableConfigurationProperties(GroupServiceProperties.class)
public class HttpGroupMembershipClient implements GroupMembershipClient {

	private static final Logger log = LoggerFactory.getLogger(HttpGroupMembershipClient.class);
	private static final String HEADER_REQUEST_ID = "X-Request-Id";

	private final RestClient restClient;

	@Autowired
	public HttpGroupMembershipClient(GroupServiceProperties properties) {
		Objects.requireNonNull(properties, "properties must not be null");
		properties.validate();

		SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
		requestFactory.setConnectTimeout(Math.toIntExact(properties.getConnectTimeout().toMillis()));
		requestFactory.setReadTimeout(Math.toIntExact(properties.getReadTimeout().toMillis()));

		this.restClient = RestClient.builder()
				.baseUrl(trimTrailingSlash(properties.getBaseUrl()))
				.requestFactory(requestFactory)
				.build();
	}

	/**
	 * Constructor for unit tests using a pre-configured {@link RestClient}.
	 */
	HttpGroupMembershipClient(RestClient restClient) {
		this.restClient = Objects.requireNonNull(restClient, "restClient must not be null");
	}

	@Override
	public boolean isGroupMember(UUID groupId, UUID userId) {
		Objects.requireNonNull(groupId, "Group ID must not be null");
		Objects.requireNonNull(userId, "User ID must not be null");

		HttpServletRequest currentRequest = currentHttpRequest();
		String authorization = currentRequest != null ? currentRequest.getHeader(HttpHeaders.AUTHORIZATION) : null;
		String correlationId = currentRequest != null ? currentRequest.getHeader(HEADER_REQUEST_ID) : null;

		try {
			GroupResponsePayload group = restClient.get()
					.uri("/api/groups/{groupId}", groupId)
					.headers(headers -> {
						if (authorization != null && !authorization.isBlank()) {
							headers.set(HttpHeaders.AUTHORIZATION, authorization);
						}
						if (correlationId != null && !correlationId.isBlank()) {
							headers.set(HEADER_REQUEST_ID, correlationId.trim());
						}
					})
					.retrieve()
					.body(GroupResponsePayload.class);

			if (group == null || group.members() == null) {
				throw new GroupMembershipUnavailableException(
						"Group Service returned an incomplete membership payload for group " + groupId
				);
			}

			return group.members().stream()
					.filter(Objects::nonNull)
					.map(GroupMemberPayload::userId)
					.filter(id -> id != null && !id.isBlank())
					.anyMatch(memberId -> matchesUserId(memberId, userId));
		} catch (HttpClientErrorException.Forbidden ex) {
			log.debug("Group Service denied access (HTTP 403) for group {}", groupId);
			return false;
		} catch (HttpClientErrorException.NotFound ex) {
			log.debug("Group {} not found while checking membership", groupId);
			return false;
		} catch (HttpClientErrorException.Unauthorized ex) {
			log.debug("Group Service rejected authentication (HTTP 401) for group {}", groupId);
			throw new InsufficientAuthenticationException(
					"Authentication was rejected during group membership verification.", ex
			);
		} catch (RestClientResponseException ex) {
			log.warn("Group Service membership lookup returned HTTP {} for group {}",
					ex.getStatusCode().value(), groupId);
			throw new GroupMembershipUnavailableException(
					"Group membership verification is currently unavailable.", ex
			);
		} catch (RestClientException ex) {
			log.warn("Group Service membership lookup failed ({}) for group {}",
					ex.getClass().getSimpleName(), groupId);
			throw new GroupMembershipUnavailableException(
					"Group membership verification is currently unavailable.", ex
			);
		}
	}

	private static boolean matchesUserId(String rawMemberUserId, UUID expectedUserId) {
		try {
			return expectedUserId.equals(UUID.fromString(rawMemberUserId.trim()));
		} catch (IllegalArgumentException ex) {
			return false;
		}
	}

	private static HttpServletRequest currentHttpRequest() {
		RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
		if (attributes instanceof ServletRequestAttributes servletAttributes) {
			return servletAttributes.getRequest();
		}
		return null;
	}

	private static String trimTrailingSlash(String baseUrl) {
		String trimmed = baseUrl.trim();
		while (trimmed.endsWith("/")) {
			trimmed = trimmed.substring(0, trimmed.length() - 1);
		}
		return trimmed;
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record GroupResponsePayload(String groupId, List<GroupMemberPayload> members) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record GroupMemberPayload(String userId, String role) {
	}
}
