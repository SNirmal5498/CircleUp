package com.circleup.call.livekit;

import java.time.Instant;
import java.util.UUID;

/**
 * Abstraction for LiveKit SFU room lifecycle and participant access token generation.
 * Implementations must fail securely with {@link LiveKitUnavailableException} when LiveKit
 * is disabled, misconfigured, or unreachable — never fake success.
 */
public interface LiveKitClient {

	void createRoom(String roomName);

	void deleteRoom(String roomName);

	LiveKitAccessToken generateParticipantToken(String roomName, UUID userId);

	record LiveKitAccessToken(String token, String serverUrl, Instant expiresAt) {
	}
}
