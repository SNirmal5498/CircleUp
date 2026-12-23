package com.circleup.call.service;

import com.circleup.call.client.GroupMembershipClient;
import com.circleup.call.client.GroupMembershipUnavailableException;
import com.circleup.call.dto.CallJoinResponse;
import com.circleup.call.dto.CallParticipantResponse;
import com.circleup.call.dto.CallSessionResponse;
import com.circleup.call.dto.StartCallRequest;
import com.circleup.call.entity.CallParticipant;
import com.circleup.call.entity.CallSession;
import com.circleup.call.entity.CallStatus;
import com.circleup.call.entity.CallType;
import com.circleup.call.entity.ParticipantStatus;
import com.circleup.call.livekit.LiveKitClient;
import com.circleup.call.livekit.LiveKitUnavailableException;
import com.circleup.call.repository.CallParticipantRepository;
import com.circleup.call.repository.CallSessionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CallServiceTest {

	private CallSessionRepository callSessionRepository;
	private CallParticipantRepository callParticipantRepository;
	private GroupMembershipClient groupMembershipClient;
	private LiveKitClient liveKitClient;
	private CallService callService;

	private final UUID groupId = UUID.randomUUID();
	private final UUID ownerId = UUID.randomUUID();
	private final UUID memberId = UUID.randomUUID();

	@BeforeEach
	void setUp() {
		callSessionRepository = mock(CallSessionRepository.class);
		callParticipantRepository = mock(CallParticipantRepository.class);
		groupMembershipClient = mock(GroupMembershipClient.class);
		liveKitClient = mock(LiveKitClient.class);
		callService = new CallService(callSessionRepository, callParticipantRepository, groupMembershipClient, liveKitClient);
	}

	@Test
	void startCallCreatesRoomAndPersistsSessionAndCreator() {
		when(groupMembershipClient.isGroupMember(groupId, ownerId)).thenReturn(true);
		when(callSessionRepository.findFirstByGroupIdAndStatus(groupId, CallStatus.ACTIVE)).thenReturn(Optional.empty());
		when(liveKitClient.generateParticipantToken(anyString(), any()))
				.thenReturn(new LiveKitClient.LiveKitAccessToken("lk-token", "wss://lk.example", Instant.now().plusSeconds(900)));
		when(callSessionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
		when(callParticipantRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

		CallJoinResponse resp = callService.startCall(ownerId, new StartCallRequest(groupId, CallType.VIDEO));
		assertEquals(CallStatus.ACTIVE, resp.call().status());
		assertEquals(CallType.VIDEO, resp.call().callType());
		assertEquals("lk-token", resp.livekitToken());
		assertEquals(1, resp.call().participants().size());
		verify(liveKitClient).createRoom(resp.call().roomName());
	}

	@Test
	void startCallRejectsNonMemberAndUnavailableGroupService() {
		when(groupMembershipClient.isGroupMember(groupId, memberId)).thenReturn(false);
		assertThrows(GroupAccessDeniedException.class,
				() -> callService.startCall(memberId, new StartCallRequest(groupId, CallType.AUDIO)));

		when(groupMembershipClient.isGroupMember(groupId, memberId))
				.thenThrow(new GroupMembershipUnavailableException("down"));
		assertThrows(GroupMembershipUnavailableException.class,
				() -> callService.startCall(memberId, new StartCallRequest(groupId, CallType.AUDIO)));
		verify(callSessionRepository, never()).save(any());
	}

	@Test
	void startCallDoesNotPersistWhenLiveKitUnavailable() {
		when(groupMembershipClient.isGroupMember(groupId, ownerId)).thenReturn(true);
		when(callSessionRepository.findFirstByGroupIdAndStatus(groupId, CallStatus.ACTIVE)).thenReturn(Optional.empty());
		doThrow(new LiveKitUnavailableException("disabled")).when(liveKitClient).createRoom(anyString());

		assertThrows(LiveKitUnavailableException.class,
				() -> callService.startCall(ownerId, new StartCallRequest(groupId, CallType.AUDIO)));
		verify(callSessionRepository, never()).save(any());
	}

	@Test
	void startCallCleansUpRoomWhenTokenGenerationFails() {
		when(groupMembershipClient.isGroupMember(groupId, ownerId)).thenReturn(true);
		when(callSessionRepository.findFirstByGroupIdAndStatus(groupId, CallStatus.ACTIVE)).thenReturn(Optional.empty());
		when(liveKitClient.generateParticipantToken(anyString(), any()))
				.thenThrow(new LiveKitUnavailableException("token error"));

		assertThrows(LiveKitUnavailableException.class,
				() -> callService.startCall(ownerId, new StartCallRequest(groupId, CallType.VIDEO)));
		verify(liveKitClient).deleteRoom(anyString());
		verify(callSessionRepository, never()).save(any());
	}

	@Test
	void startCallCleansUpRoomAndMapsConflictOnUniqueActiveGroupRace() {
		when(groupMembershipClient.isGroupMember(groupId, ownerId)).thenReturn(true);
		when(callSessionRepository.findFirstByGroupIdAndStatus(groupId, CallStatus.ACTIVE)).thenReturn(Optional.empty());
		when(liveKitClient.generateParticipantToken(anyString(), any()))
				.thenReturn(new LiveKitClient.LiveKitAccessToken("lk-token", "wss://lk.example", Instant.now().plusSeconds(900)));
		when(callSessionRepository.save(any())).thenThrow(new DataIntegrityViolationException("uk_call_sessions_active_group"));

		assertThrows(ResourceConflictException.class,
				() -> callService.startCall(ownerId, new StartCallRequest(groupId, CallType.VIDEO)));
		verify(liveKitClient).deleteRoom(anyString());
	}

	@Test
	void startCallRejectsDuplicateActiveCall() {
		CallSession existing = new CallSession(UUID.randomUUID(), groupId, ownerId, "room-1", CallType.AUDIO, Instant.now());
		when(groupMembershipClient.isGroupMember(groupId, ownerId)).thenReturn(true);
		when(callSessionRepository.findFirstByGroupIdAndStatus(groupId, CallStatus.ACTIVE)).thenReturn(Optional.of(existing));

		assertThrows(ResourceConflictException.class,
				() -> callService.startCall(ownerId, new StartCallRequest(groupId, CallType.VIDEO)));
	}

	@Test
	void joinHandlesConcurrentDuplicateInsertIdempotently() {
		UUID callId = UUID.randomUUID();
		CallSession session = new CallSession(callId, groupId, ownerId, "room-1", CallType.VIDEO, Instant.now());
		CallParticipant existing = new CallParticipant(UUID.randomUUID(), callId, memberId, Instant.now());
		when(callSessionRepository.findById(callId)).thenReturn(Optional.of(session));
		when(groupMembershipClient.isGroupMember(groupId, memberId)).thenReturn(true);
		when(liveKitClient.generateParticipantToken("room-1", memberId))
				.thenReturn(new LiveKitClient.LiveKitAccessToken("tok-race", "wss://lk.example", Instant.now().plusSeconds(900)));
		when(callParticipantRepository.findByCallIdAndUserId(callId, memberId))
				.thenReturn(Optional.empty())
				.thenReturn(Optional.of(existing));
		when(callParticipantRepository.save(any())).thenThrow(new DataIntegrityViolationException("uk_call_participants_call_user"));
		when(callParticipantRepository.findByCallIdOrderByJoinedAtAsc(callId)).thenReturn(List.of(existing));

		CallJoinResponse resp = callService.joinCall(memberId, callId);
		assertEquals("tok-race", resp.livekitToken());
		assertEquals(1, resp.call().participants().size());
	}

	@Test
	void joinAndLeaveLifecycleWorksAndRejectsEndedCalls() {
		UUID callId = UUID.randomUUID();
		CallSession session = new CallSession(callId, groupId, ownerId, "room-1", CallType.VIDEO, Instant.now());
		when(callSessionRepository.findById(callId)).thenReturn(Optional.of(session));
		when(groupMembershipClient.isGroupMember(groupId, memberId)).thenReturn(true);
		when(liveKitClient.generateParticipantToken("room-1", memberId))
				.thenReturn(new LiveKitClient.LiveKitAccessToken("tok-2", "wss://lk.example", Instant.now().plusSeconds(900)));
		when(callParticipantRepository.findByCallIdAndUserId(callId, memberId)).thenReturn(Optional.empty());
		when(callParticipantRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
		when(callParticipantRepository.findByCallIdOrderByJoinedAtAsc(callId)).thenReturn(List.of());

		CallJoinResponse join = callService.joinCall(memberId, callId);
		assertEquals("tok-2", join.livekitToken());

		CallParticipant joined = new CallParticipant(UUID.randomUUID(), callId, memberId, Instant.now());
		when(callParticipantRepository.findByCallIdAndUserId(callId, memberId)).thenReturn(Optional.of(joined));
		CallParticipantResponse left = callService.leaveCall(memberId, callId);
		assertEquals(ParticipantStatus.LEFT, left.status());

		// Ended call rejects both join and leave with 409
		session.end(ownerId, Instant.now());
		assertNull(session.getActiveGroupId());
		assertThrows(ResourceConflictException.class, () -> callService.leaveCall(memberId, callId));
		assertThrows(ResourceConflictException.class, () -> callService.joinCall(memberId, callId));
	}

	@Test
	void endCallRequiresCreatorAndMarksParticipantsLeft() {
		UUID callId = UUID.randomUUID();
		CallSession session = new CallSession(callId, groupId, ownerId, "room-1", CallType.VIDEO, Instant.now());
		when(callSessionRepository.findById(callId)).thenReturn(Optional.of(session));
		when(groupMembershipClient.isGroupMember(groupId, memberId)).thenReturn(true);
		when(groupMembershipClient.isGroupMember(groupId, ownerId)).thenReturn(true);

		assertThrows(GroupAccessDeniedException.class, () -> callService.endCall(memberId, callId));

		CallParticipant p = new CallParticipant(UUID.randomUUID(), callId, ownerId, Instant.now());
		when(callSessionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
		when(callParticipantRepository.findByCallIdAndStatus(callId, ParticipantStatus.JOINED)).thenReturn(List.of(p));
		when(callParticipantRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
		when(callParticipantRepository.findByCallIdOrderByJoinedAtAsc(callId)).thenReturn(List.of(p));

		CallSessionResponse ended = callService.endCall(ownerId, callId);
		assertEquals(CallStatus.ENDED, ended.status());
		assertNull(session.getActiveGroupId());
		assertEquals(ParticipantStatus.LEFT, p.getStatus());
		verify(liveKitClient).deleteRoom("room-1");
	}
}
