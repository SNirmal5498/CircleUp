package com.circleup.call.repository;

import com.circleup.call.entity.CallParticipant;
import com.circleup.call.entity.ParticipantStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CallParticipantRepository extends JpaRepository<CallParticipant, UUID> {

	List<CallParticipant> findByCallIdOrderByJoinedAtAsc(UUID callId);

	Optional<CallParticipant> findByCallIdAndUserId(UUID callId, UUID userId);

	List<CallParticipant> findByCallIdAndStatus(UUID callId, ParticipantStatus status);
}
