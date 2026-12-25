package com.circleup.call.dto;

import com.circleup.call.entity.CallParticipant;
import com.circleup.call.entity.ParticipantStatus;

import java.time.Instant;
import java.util.UUID;

public record CallParticipantResponse(
		UUID id,
		UUID callId,
		UUID userId,
		ParticipantStatus status,
		Instant joinedAt,
		Instant leftAt
) {
	public static CallParticipantResponse from(CallParticipant participant) {
		return new CallParticipantResponse(
				participant.getId(),
				participant.getCallId(),
				participant.getUserId(),
				participant.getStatus(),
				participant.getJoinedAt(),
				participant.getLeftAt()
		);
	}
}
