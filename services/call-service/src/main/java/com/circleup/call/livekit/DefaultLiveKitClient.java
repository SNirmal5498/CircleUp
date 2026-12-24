package com.circleup.call.livekit;

import com.circleup.call.config.LiveKitProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtEncodingException;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Production LiveKit SFU adapter using LiveKit's Twirp HTTP RoomService API and HS256 JWT tokens.
 * Fails closed with {@link LiveKitUnavailableException} whenever disabled, misconfigured,
 * insecurely configured in {@code prod}, or unreachable.
 */
@Component
public class DefaultLiveKitClient implements LiveKitClient {

	private static final Logger log = LoggerFactory.getLogger(DefaultLiveKitClient.class);
	private static final int MIN_SECRET_BYTES = 32;

	private final LiveKitProperties properties;
	private final RestClient restClient;
	private final Clock clock;
	private final boolean prodProfileActive;

	@Autowired
	public DefaultLiveKitClient(LiveKitProperties properties, Environment environment) {
		this(properties, Clock.systemUTC(), null,
				environment != null && Arrays.asList(environment.getActiveProfiles()).contains("prod"));
	}

	DefaultLiveKitClient(LiveKitProperties properties, Clock clock, RestClient restClient) {
		this(properties, clock, restClient, false);
	}

	DefaultLiveKitClient(LiveKitProperties properties, Clock clock, RestClient restClient, boolean prodProfileActive) {
		this.properties = Objects.requireNonNull(properties, "properties must not be null");
		this.clock = Objects.requireNonNull(clock, "clock must not be null");
		this.prodProfileActive = prodProfileActive;
		if (restClient != null) {
			this.restClient = restClient;
		} else {
			SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
			factory.setConnectTimeout(Math.toIntExact(safePositive(properties.getConnectTimeout(), Duration.ofSeconds(3)).toMillis()));
			factory.setReadTimeout(Math.toIntExact(safePositive(properties.getReadTimeout(), Duration.ofSeconds(5)).toMillis()));
			this.restClient = RestClient.builder().requestFactory(factory).build();
		}
	}

	@Override
	public void createRoom(String roomName) {
		ensureConfigured();
		String endpoint = httpBaseUrl(properties.getUrl()) + "/twirp/livekit.RoomService/CreateRoom";
		String adminToken = signAdminToken(Map.of("roomCreate", true));
		try {
			restClient.post()
					.uri(endpoint)
					.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
					.contentType(MediaType.APPLICATION_JSON)
					.body(Map.of("name", roomName))
					.retrieve()
					.toBodilessEntity();
		} catch (RestClientException ex) {
			log.warn("LiveKit CreateRoom failed for room={} ({})", roomName, ex.getClass().getSimpleName());
			throw new LiveKitUnavailableException("Call server is currently unavailable.", ex);
		}
	}

	@Override
	public void deleteRoom(String roomName) {
		ensureConfigured();
		String endpoint = httpBaseUrl(properties.getUrl()) + "/twirp/livekit.RoomService/DeleteRoom";
		String adminToken = signAdminToken(Map.of("roomCreate", true, "roomAdmin", true, "room", roomName));
		try {
			restClient.post()
					.uri(endpoint)
					.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
					.contentType(MediaType.APPLICATION_JSON)
					.body(Map.of("room", roomName))
					.retrieve()
					.toBodilessEntity();
		} catch (RestClientException ex) {
			log.warn("LiveKit DeleteRoom failed for room={} ({})", roomName, ex.getClass().getSimpleName());
			throw new LiveKitUnavailableException("Call server failed to close the room.", ex);
		}
	}

	@Override
	public LiveKitAccessToken generateParticipantToken(String roomName, UUID userId) {
		ensureConfigured();
		Objects.requireNonNull(userId, "userId must not be null");
		Instant now = clock.instant();
		Duration ttl = safePositive(properties.getTokenTtl(), Duration.ofMinutes(15));
		Instant expiresAt = now.plus(ttl);
		JwtClaimsSet claims = JwtClaimsSet.builder()
				.issuer(properties.getApiKey())
				.subject(userId.toString())
				.notBefore(now)
				.expiresAt(expiresAt)
				.claim("video", Map.of(
						"roomJoin", true,
						"room", roomName,
						"canPublish", true,
						"canSubscribe", true
				))
				.build();
		return new LiveKitAccessToken(signToken(claims), resolvedPublicUrl(), expiresAt);
	}

	String resolvedPublicUrl() {
		if (properties.getPublicUrl() != null && !properties.getPublicUrl().isBlank()) {
			return properties.getPublicUrl().trim();
		}
		return properties.getUrl().trim();
	}

	String signAdminToken(Map<String, Object> videoGrant) {
		Instant now = clock.instant();
		JwtClaimsSet claims = JwtClaimsSet.builder()
				.issuer(properties.getApiKey())
				.notBefore(now)
				.expiresAt(now.plus(Duration.ofMinutes(2)))
				.claim("video", videoGrant)
				.build();
		return signToken(claims);
	}

	private String signToken(JwtClaimsSet claims) {
		SecretKey key = new SecretKeySpec(properties.getApiSecret().getBytes(StandardCharsets.UTF_8), "HmacSHA256");
		try {
			return NimbusJwtEncoder.withSecretKey(key).algorithm(MacAlgorithm.HS256).build()
					.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
					.getTokenValue();
		} catch (JwtEncodingException ex) {
			throw new LiveKitUnavailableException("Unable to sign a LiveKit token.", ex);
		}
	}

	private void ensureConfigured() {
		if (!properties.isEnabled()) {
			throw new LiveKitUnavailableException("LiveKit call service integration is disabled.");
		}
		if (properties.getUrl() == null || properties.getUrl().isBlank()
				|| properties.getApiKey() == null || properties.getApiKey().isBlank()
				|| properties.getApiSecret() == null
				|| properties.getApiSecret().getBytes(StandardCharsets.UTF_8).length < MIN_SECRET_BYTES) {
			throw new LiveKitUnavailableException("LiveKit credentials or URL are not properly configured.");
		}
		if (prodProfileActive) {
			String lowerUrl = properties.getUrl().trim().toLowerCase(Locale.ROOT);
			String lowerPublicUrl = resolvedPublicUrl().toLowerCase(Locale.ROOT);
			if (!lowerUrl.startsWith("wss://") && !lowerUrl.startsWith("https://")) {
				throw new LiveKitUnavailableException("Insecure LiveKit URL scheme is forbidden in production.");
			}
			if (!lowerPublicUrl.startsWith("wss://") && !lowerPublicUrl.startsWith("https://")) {
				throw new LiveKitUnavailableException("Insecure LiveKit public URL scheme is forbidden in production.");
			}
		}
	}

	static String httpBaseUrl(String rawUrl) {
		String trimmed = rawUrl.trim();
		while (trimmed.endsWith("/")) {
			trimmed = trimmed.substring(0, trimmed.length() - 1);
		}
		if (trimmed.startsWith("wss://")) {
			return "https://" + trimmed.substring("wss://".length());
		}
		if (trimmed.startsWith("ws://")) {
			return "http://" + trimmed.substring("ws://".length());
		}
		return trimmed;
	}

	private static Duration safePositive(Duration value, Duration fallback) {
		return (value == null || value.isZero() || value.isNegative()) ? fallback : value;
	}
}
