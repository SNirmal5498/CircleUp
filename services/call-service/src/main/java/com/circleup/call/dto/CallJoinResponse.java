package com.circleup.call.dto;

import java.time.Instant;

public record CallJoinResponse(
		CallSessionResponse call,
		String livekitToken,
		String livekitUrl,
		Instant tokenExpiresAt
) {
}
