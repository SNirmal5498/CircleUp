package com.circleup.event.client;

import com.circleup.event.config.GroupServiceProperties;
import com.circleup.event.security.CorrelationIdFilter;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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

import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Component
public class HttpGroupMembershipClient implements GroupMembershipClient {

    private static final Logger log =
            LoggerFactory.getLogger(HttpGroupMembershipClient.class);

    private final RestClient restClient;

    public HttpGroupMembershipClient(GroupServiceProperties properties) {
        Objects.requireNonNull(properties, "properties must not be null");
        properties.validate();

        SimpleClientHttpRequestFactory requestFactory =
                new SimpleClientHttpRequestFactory();

        requestFactory.setConnectTimeout(
                Math.toIntExact(properties.getConnectTimeout().toMillis()));

        requestFactory.setReadTimeout(
                Math.toIntExact(properties.getReadTimeout().toMillis()));

        this.restClient = RestClient.builder()
                .baseUrl(trimTrailingSlash(properties.getBaseUrl()))
                .requestFactory(requestFactory)
                .build();
    }

    @Override
    public boolean isGroupMember(UUID groupId, UUID userId) {

        Objects.requireNonNull(groupId, "Group ID must not be null");
        Objects.requireNonNull(userId, "User ID must not be null");

        GroupResponsePayload group = fetchGroupPayload(groupId, userId);
        if (group == null) {
            return false;
        }

        return group.members().stream()
                .filter(Objects::nonNull)
                .map(GroupMemberPayload::userId)
                .filter(id -> id != null && !id.isBlank())
                .anyMatch(memberId -> matchesUserId(memberId, userId));
    }

    @Override
    public boolean isGroupOwner(UUID groupId, UUID userId) {
        Objects.requireNonNull(groupId, "Group ID must not be null");
        Objects.requireNonNull(userId, "User ID must not be null");

        GroupResponsePayload group = fetchGroupPayload(groupId, userId);
        if (group == null) {
            return false;
        }

        return group.members().stream()
                .filter(Objects::nonNull)
                .filter(member -> member.userId() != null && matchesUserId(member.userId(), userId))
                .anyMatch(member -> "OWNER".equalsIgnoreCase(
                        member.role() == null ? "" : member.role().trim()
                ));
    }

    private GroupResponsePayload fetchGroupPayload(UUID groupId, UUID userId) {
        HttpServletRequest currentRequest = currentHttpRequest();

        String authorization = currentRequest != null
                ? currentRequest.getHeader(HttpHeaders.AUTHORIZATION)
                : null;

        String correlationId =
                CorrelationIdFilter.resolveFromRequest(currentRequest);

        try {
            GroupResponsePayload group = restClient.get()
                    .uri("/api/groups/{groupId}", groupId)
                    .headers(headers -> {
                        if (authorization != null && !authorization.isBlank()) {
                            headers.set(HttpHeaders.AUTHORIZATION, authorization);
                        }

                        if (correlationId != null && !correlationId.isBlank()) {
                            headers.set(
                                    CorrelationIdFilter.CORRELATION_HEADER,
                                    correlationId);
                        }
                    })
                    .retrieve()
                    .body(GroupResponsePayload.class);

            if (group == null || group.members() == null) {
                throw new GroupMembershipUnavailableException(
                        "Group Service returned an incomplete membership payload for group "
                                + groupId);
            }

            return group;

                } catch (HttpClientErrorException.Forbidden ex) {
            log.debug(
                    "User {} is not allowed to access group {}",
                    userId, groupId);
            return null;

        } catch (HttpClientErrorException.NotFound ex) {
            log.debug(
                    "Group {} not found while checking membership for user {}",
                    groupId, userId);
            return null;

        } catch (RestClientResponseException ex) {
            log.warn(
                    "Group Service membership lookup returned HTTP {} for group {}",
                    ex.getStatusCode().value(), groupId);

            throw new GroupMembershipUnavailableException(
                    "Group membership verification is currently unavailable.", ex);

        } catch (RestClientException ex) {
            log.warn(
                    "Group Service membership lookup failed ({}) for group {}",
                    ex.getClass().getSimpleName(), groupId);

            throw new GroupMembershipUnavailableException(
                    "Group membership verification is currently unavailable.", ex);
        }
    }

    private static boolean matchesUserId(
            String rawMemberUserId, UUID expectedUserId) {

        try {
            return expectedUserId.equals(
                    UUID.fromString(rawMemberUserId.trim()));
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    private static HttpServletRequest currentHttpRequest() {

        RequestAttributes attributes =
                RequestContextHolder.getRequestAttributes();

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
    record GroupResponsePayload(
            String groupId,
            List<GroupMemberPayload> members) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record GroupMemberPayload(
            String userId,
            String role) {
    }
}
