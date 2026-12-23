package com.circleup.call.dto;

import com.circleup.call.entity.CallSession;
import com.circleup.call.entity.CallStatus;
import com.circleup.call.entity.CallType;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record CallSessionResponse(
		UUID id,
		UUID groupId,
		UUID createdByUserId,
		String roomName,
		CallType callType,
		CallStatus status,
		Instant startedAt,
		Instant endedAt,
		UUID endedByUserId,
		List<CallParticipantResponse> participants
) {
	public static CallSessionResponse from(CallSession session, List<CallParticipantResponse> participants) {
		return new CallSessionResponse(
				session.getId(),
				session.getGroupId(),
				session.getCreatedByUserId(),
				session.getRoomName(),
				session.getCallType(),
				session.getStatus(),
				session.getStartedAt(),
				session.getEndedAt(),
				session.getEndedByUserId(),
				participants
		);
	}
}
