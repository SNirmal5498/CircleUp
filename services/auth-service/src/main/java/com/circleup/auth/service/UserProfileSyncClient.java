package com.circleup.auth.service;

import com.circleup.auth.config.UserProfileSyncProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.Map;
import java.util.UUID;

/**
 * Best-effort HTTP client that initializes a matching User Service profile after registration.
 * Never logs raw email addresses, tokens, or passwords, and never fails registration if
 * User Service is temporarily unavailable.
 */
@Component
public class UserProfileSyncClient {

	private static final Logger log = LoggerFactory.getLogger(UserProfileSyncClient.class);

	private final UserProfileSyncProperties properties;
	private final RestClient restClient;

	public UserProfileSyncClient(UserProfileSyncProperties properties) {
		this.properties = properties;
		SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
		int timeout = Math.max(500, properties.getTimeoutMs());
		factory.setConnectTimeout(timeout);
		factory.setReadTimeout(timeout);
		this.restClient = RestClient.builder()
				.requestFactory(factory)
				.baseUrl(properties.getBaseUrl())
				.build();
	}

	public void syncAfterRegistration(UUID userId, String email, String accessToken) {
		syncAfterRegistration(userId, email, null, accessToken);
	}

	public void syncAfterRegistration(UUID userId, String email, String requestedFullName, String accessToken) {
		if (!properties.isSyncEnabled()
				|| userId == null
				|| email == null
				|| email.isBlank()
				|| accessToken == null
				|| accessToken.isBlank()) {
			return;
		}
		String fullName = requestedFullName != null && !requestedFullName.isBlank()
				? requestedFullName.trim()
				: deriveDisplayName(email);
		try {
			restClient.post()
					.uri("/api/users")
					.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
					.contentType(MediaType.APPLICATION_JSON)
					.body(Map.of(
							"fullName", fullName,
							"email", email.trim()
					))
					.retrieve()
					.toBodilessEntity();
		} catch (RuntimeException ex) {
			log.warn("Best-effort User Service profile sync failed for userId={} ({})",
					userId, ex.getClass().getSimpleName());
		}
	}

	static String deriveDisplayName(String email) {
		String trimmed = email.trim();
		int atIndex = trimmed.indexOf('@');
		String localPart = atIndex > 0 ? trimmed.substring(0, atIndex) : trimmed;
		String cleaned = localPart.replace('.', ' ').replace('_', ' ').replace('-', ' ').trim();
		return cleaned.isEmpty() ? "CircleUp Member" : cleaned;
	}
}
