package com.circleup.call.livekit;

import com.circleup.call.config.LiveKitProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DefaultLiveKitClientTest {

	private static final String TEST_SECRET = "livekit-test-secret-key-minimum-32-bytes-long";

	@Test
	void failsClosedWhenDisabledOrMisconfigured() {
		LiveKitProperties disabled = new LiveKitProperties();
		disabled.setEnabled(false);
		DefaultLiveKitClient client = new DefaultLiveKitClient(disabled, new MockEnvironment());

		assertThrows(LiveKitUnavailableException.class, () -> client.createRoom("room-1"));
		assertThrows(LiveKitUnavailableException.class, () -> client.generateParticipantToken("room-1", UUID.randomUUID()));

		LiveKitProperties missingSecret = new LiveKitProperties();
		missingSecret.setEnabled(true);
		missingSecret.setUrl("wss://livekit.example");
		missingSecret.setApiKey("key1");
		missingSecret.setApiSecret("short");
		assertThrows(LiveKitUnavailableException.class,
				() -> new DefaultLiveKitClient(missingSecret, new MockEnvironment()).generateParticipantToken("room-1", UUID.randomUUID()));
	}

	@Test
	void rejectsInsecureHttpAndWsUrlsInProdProfile() {
		MockEnvironment prod = new MockEnvironment();
		prod.setActiveProfiles("prod");

		LiveKitProperties wsProps = new LiveKitProperties();
		wsProps.setEnabled(true);
		wsProps.setUrl("ws://livekit.internal:7880");
		wsProps.setApiKey("lk-key");
		wsProps.setApiSecret(TEST_SECRET);

		assertThrows(LiveKitUnavailableException.class,
				() -> new DefaultLiveKitClient(wsProps, prod).generateParticipantToken("room-1", UUID.randomUUID()));
		assertThrows(LiveKitUnavailableException.class,
				() -> new DefaultLiveKitClient(wsProps, prod).createRoom("room-1"));

		wsProps.setUrl("http://livekit.internal:7880");
		assertThrows(LiveKitUnavailableException.class,
				() -> new DefaultLiveKitClient(wsProps, prod).generateParticipantToken("room-1", UUID.randomUUID()));
	}

	@Test
	@SuppressWarnings("unchecked")
	void generatesSignedLiveKitParticipantAndScopedAdminTokens() {
		Instant fixed = Instant.parse("2026-12-23T12:00:00Z");
		LiveKitProperties props = new LiveKitProperties();
		props.setEnabled(true);
		props.setUrl("wss://livekit.circleup.local");
		props.setApiKey("lk-api-key");
		props.setApiSecret(TEST_SECRET);
		props.setTokenTtl(Duration.ofMinutes(15));

		UUID userId = UUID.randomUUID();
		DefaultLiveKitClient client = new DefaultLiveKitClient(props, Clock.fixed(fixed, ZoneOffset.UTC), null, true);
		LiveKitClient.LiveKitAccessToken result = client.generateParticipantToken("circleup-room-1", userId);

		assertEquals("wss://livekit.circleup.local", result.serverUrl());
		assertEquals(fixed.plus(Duration.ofMinutes(15)), result.expiresAt());

		Claims claims = Jwts.parser()
				.verifyWith(Keys.hmacShaKeyFor(TEST_SECRET.getBytes(StandardCharsets.UTF_8)))
				.clock(() -> java.util.Date.from(fixed.plusSeconds(10)))
				.build()
				.parseSignedClaims(result.token())
				.getPayload();
		assertEquals("lk-api-key", claims.getIssuer());
		assertEquals(userId.toString(), claims.getSubject());
		Map<String, Object> video = (Map<String, Object>) claims.get("video");
		assertTrue((Boolean) video.get("roomJoin"));
		assertEquals("circleup-room-1", video.get("room"));

		String deleteGrantJwt = client.signAdminToken(Map.of("roomCreate", true, "roomAdmin", true, "room", "circleup-room-1"));
		Claims adminClaims = Jwts.parser()
				.verifyWith(Keys.hmacShaKeyFor(TEST_SECRET.getBytes(StandardCharsets.UTF_8)))
				.clock(() -> java.util.Date.from(fixed.plusSeconds(10)))
				.build()
				.parseSignedClaims(deleteGrantJwt)
				.getPayload();
		Map<String, Object> adminVideo = (Map<String, Object>) adminClaims.get("video");
		assertTrue((Boolean) adminVideo.get("roomAdmin"));
		assertEquals("circleup-room-1", adminVideo.get("room"));
	}

	@Test
	void convertsWebSocketUrlToHttpForTwirp() {
		assertEquals("https://lk.example:7880", DefaultLiveKitClient.httpBaseUrl("wss://lk.example:7880/"));
		assertEquals("http://lk.example:7880", DefaultLiveKitClient.httpBaseUrl("ws://lk.example:7880"));
	}

	@Test
	void returnsPublicUrlSeparatelyFromInternalUrlAndEnforcesWssInProd() {
		LiveKitProperties devProps = new LiveKitProperties();
		devProps.setEnabled(true);
		devProps.setUrl("ws://livekit:7880");
		devProps.setPublicUrl("ws://localhost:7880");
		devProps.setApiKey("lk-key");
		devProps.setApiSecret(TEST_SECRET);

		DefaultLiveKitClient devClient = new DefaultLiveKitClient(devProps, Clock.systemUTC(), null, false);
		LiveKitClient.LiveKitAccessToken token = devClient.generateParticipantToken("circleup-room-pub", UUID.randomUUID());
		assertEquals("ws://localhost:7880", token.serverUrl());
		assertEquals("http://livekit:7880", DefaultLiveKitClient.httpBaseUrl(devProps.getUrl()));

		LiveKitProperties badProdProps = new LiveKitProperties();
		badProdProps.setEnabled(true);
		badProdProps.setUrl("wss://livekit.internal:7880");
		badProdProps.setPublicUrl("ws://insecure.example:7880");
		badProdProps.setApiKey("lk-key");
		badProdProps.setApiSecret(TEST_SECRET);
		DefaultLiveKitClient prodClient = new DefaultLiveKitClient(badProdProps, Clock.systemUTC(), null, true);
		assertThrows(LiveKitUnavailableException.class,
				() -> prodClient.generateParticipantToken("circleup-room-pub", UUID.randomUUID()));
	}
}
