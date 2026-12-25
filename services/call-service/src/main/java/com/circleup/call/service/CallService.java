package com.circleup.call.service;

import com.circleup.call.client.GroupMembershipClient;
import com.circleup.call.dto.CallJoinResponse;
import com.circleup.call.dto.CallParticipantResponse;
import com.circleup.call.dto.CallSessionResponse;
import com.circleup.call.dto.StartCallRequest;
import com.circleup.call.entity.CallParticipant;
import com.circleup.call.entity.CallSession;
import com.circleup.call.entity.CallStatus;
import com.circleup.call.entity.ParticipantStatus;
import com.circleup.call.livekit.LiveKitClient;
import com.circleup.call.livekit.LiveKitUnavailableException;
import com.circleup.call.repository.CallParticipantRepository;
import com.circleup.call.repository.CallSessionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Orchestrates group audio/video call lifecycle, participant transitions,
 * group membership authorization, and LiveKit room/token integration.
 *
 * External LiveKit HTTP calls execute outside database transactions to avoid
 * holding JDBC connections during network latency.
 */
@Service
public class CallService {

	private static final Logger log = LoggerFactory.getLogger(CallService.class);

	private final CallSessionRepository callSessionRepository;
	private final CallParticipantRepository callParticipantRepository;
	private final GroupMembershipClient groupMembershipClient;
	private final LiveKitClient liveKitClient;
	private final TransactionTemplate txTemplate;

	@Autowired
	public CallService(
			CallSessionRepository callSessionRepository,
			CallParticipantRepository callParticipantRepository,
			GroupMembershipClient groupMembershipClient,
			LiveKitClient liveKitClient,
			PlatformTransactionManager transactionManager
	) {
		this.callSessionRepository = callSessionRepository;
		this.callParticipantRepository = callParticipantRepository;
		this.groupMembershipClient = groupMembershipClient;
		this.liveKitClient = liveKitClient;
		this.txTemplate = transactionManager != null ? new TransactionTemplate(transactionManager) : null;
	}

	/**
	 * Constructor for unit tests without a Spring {@link PlatformTransactionManager}.
	 */
	public CallService(
			CallSessionRepository callSessionRepository,
			CallParticipantRepository callParticipantRepository,
			GroupMembershipClient groupMembershipClient,
			LiveKitClient liveKitClient
	) {
		this(callSessionRepository, callParticipantRepository, groupMembershipClient, liveKitClient, null);
	}

	public CallJoinResponse startCall(UUID actorUserId, StartCallRequest request) {
		assertGroupMember(request.groupId(), actorUserId);

		callSessionRepository.findFirstByGroupIdAndStatus(request.groupId(), CallStatus.ACTIVE)
				.ifPresent(existing -> {
					throw new ResourceConflictException("An active call already exists for this group.");
				});

		UUID callId = UUID.randomUUID();
		String roomName = "circleup-" + request.groupId() + "-" + callId;

		// External LiveKit calls execute outside DB transaction
		liveKitClient.createRoom(roomName);
		try {
			LiveKitClient.LiveKitAccessToken token = liveKitClient.generateParticipantToken(roomName, actorUserId);
			CallSessionResponse sessionResp = executeInTx(() -> {
				Instant now = Instant.now();
				CallSession session = callSessionRepository.save(
						new CallSession(callId, request.groupId(), actorUserId, roomName, request.callType(), now)
				);
				CallParticipant creator = callParticipantRepository.save(
						new CallParticipant(UUID.randomUUID(), callId, actorUserId, now)
				);
				return CallSessionResponse.from(session, List.of(CallParticipantResponse.from(creator)));
			});
			return new CallJoinResponse(sessionResp, token.token(), token.serverUrl(), token.expiresAt());
		} catch (DataIntegrityViolationException ex) {
			cleanupRoomQuietly(roomName, callId);
			throw new ResourceConflictException("An active call already exists for this group.");
		} catch (RuntimeException ex) {
			cleanupRoomQuietly(roomName, callId);
			throw ex;
		}
	}

	public CallJoinResponse joinCall(UUID actorUserId, UUID callId) {
		CallSession session = requireCall(callId);
		assertGroupMember(session.getGroupId(), actorUserId);

		if (session.getStatus() != CallStatus.ACTIVE) {
			throw new ResourceConflictException("Cannot join a call that has already ended.");
		}

		// Token signing executes outside DB transaction
		LiveKitClient.LiveKitAccessToken token = liveKitClient.generateParticipantToken(session.getRoomName(), actorUserId);

		CallSessionResponse sessionResp;
		try {
			sessionResp = executeInTx(() -> {
				Instant now = Instant.now();
				CallParticipant participant = callParticipantRepository.findByCallIdAndUserId(callId, actorUserId)
						.map(existing -> {
							if (existing.getStatus() != ParticipantStatus.JOINED) {
								existing.rejoin(now);
								return callParticipantRepository.save(existing);
							}
							return existing;
						})
						.orElseGet(() -> callParticipantRepository.save(
								new CallParticipant(UUID.randomUUID(), callId, actorUserId, now)
						));
				List<CallParticipantResponse> participants = callParticipantRepository.findByCallIdOrderByJoinedAtAsc(callId)
						.stream().map(CallParticipantResponse::from).toList();
				if (participants.stream().noneMatch(p -> p.userId().equals(participant.getUserId()))) {
					participants = List.of(CallParticipantResponse.from(participant));
				}
				return CallSessionResponse.from(session, participants);
			});
		} catch (DataIntegrityViolationException ex) {
			// Concurrent join by same user: return existing record safely
			CallParticipant existing = callParticipantRepository.findByCallIdAndUserId(callId, actorUserId)
					.orElseThrow(() -> new ResourceConflictException("Concurrent join conflict; please retry."));
			List<CallParticipantResponse> participants = callParticipantRepository.findByCallIdOrderByJoinedAtAsc(callId)
					.stream().map(CallParticipantResponse::from).toList();
			if (participants.isEmpty()) {
				participants = List.of(CallParticipantResponse.from(existing));
			}
			sessionResp = CallSessionResponse.from(session, participants);
		}
		return new CallJoinResponse(sessionResp, token.token(), token.serverUrl(), token.expiresAt());
	}

	@Transactional
	public CallParticipantResponse leaveCall(UUID actorUserId, UUID callId) {
		CallSession session = requireCall(callId);
		assertGroupMember(session.getGroupId(), actorUserId);

		if (session.getStatus() == CallStatus.ENDED) {
			throw new ResourceConflictException("Cannot leave a call that has already ended.");
		}

		CallParticipant participant = callParticipantRepository.findByCallIdAndUserId(callId, actorUserId)
				.orElseThrow(() -> new ResourceNotFoundException("You are not a participant in this call."));

		if (participant.getStatus() == ParticipantStatus.JOINED) {
			participant.leave(Instant.now());
			participant = callParticipantRepository.save(participant);
		}
		return CallParticipantResponse.from(participant);
	}

	public CallSessionResponse endCall(UUID actorUserId, UUID callId) {
		CallSession session = requireCall(callId);
		assertGroupMember(session.getGroupId(), actorUserId);

		if (!session.getCreatedByUserId().equals(actorUserId)) {
			throw new GroupAccessDeniedException("Only the call creator can end this call.");
		}
		if (session.getStatus() == CallStatus.ENDED) {
			throw new ResourceConflictException("This call has already ended.");
		}

		CallSessionResponse response = executeInTx(() -> {
			Instant now = Instant.now();
			CallSession current = requireCall(callId);
			if (current.getStatus() == CallStatus.ENDED) {
				throw new ResourceConflictException("This call has already ended.");
			}
			current.end(actorUserId, now);
			current = callSessionRepository.save(current);

			List<CallParticipant> active = callParticipantRepository.findByCallIdAndStatus(callId, ParticipantStatus.JOINED);
			for (CallParticipant p : active) {
				p.leave(now);
				callParticipantRepository.save(p);
			}
			List<CallParticipantResponse> participants = callParticipantRepository.findByCallIdOrderByJoinedAtAsc(callId)
					.stream().map(CallParticipantResponse::from).toList();
			return CallSessionResponse.from(current, participants);
		});

		// Best-effort LiveKit room cleanup OUTSIDE DB transaction
		cleanupRoomQuietly(response.roomName(), callId);
		return response;
	}

	@Transactional(readOnly = true)
	public CallSessionResponse getCall(UUID actorUserId, UUID callId) {
		CallSession session = requireCall(callId);
		assertGroupMember(session.getGroupId(), actorUserId);
		List<CallParticipantResponse> participants = callParticipantRepository.findByCallIdOrderByJoinedAtAsc(callId)
				.stream().map(CallParticipantResponse::from).toList();
		return CallSessionResponse.from(session, participants);
	}

	@Transactional(readOnly = true)
	public List<CallSessionResponse> listGroupCalls(UUID actorUserId, UUID groupId) {
		assertGroupMember(groupId, actorUserId);
		return callSessionRepository.findByGroupIdOrderByCreatedAtDesc(groupId).stream()
				.map(session -> CallSessionResponse.from(
						session,
						callParticipantRepository.findByCallIdOrderByJoinedAtAsc(session.getId())
								.stream().map(CallParticipantResponse::from).toList()
				))
				.toList();
	}

	private void cleanupRoomQuietly(String roomName, UUID callId) {
		try {
			liveKitClient.deleteRoom(roomName);
		} catch (RuntimeException ex) {
			log.warn("Best-effort LiveKit room cleanup failed for call={} room={} ({})",
					callId, roomName, ex.getClass().getSimpleName());
		}
	}

	private <T> T executeInTx(java.util.function.Supplier<T> action) {
		if (txTemplate == null) {
			return action.get();
		}
		return txTemplate.execute(status -> action.get());
	}

	private CallSession requireCall(UUID callId) {
		return callSessionRepository.findById(callId)
				.orElseThrow(() -> new ResourceNotFoundException("Call not found."));
	}

	private void assertGroupMember(UUID groupId, UUID userId) {
		if (!groupMembershipClient.isGroupMember(groupId, userId)) {
			throw new GroupAccessDeniedException("You are not a member of this group.");
		}
	}
}
