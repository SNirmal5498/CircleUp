package com.circleup.call.repository;

import com.circleup.call.entity.CallSession;
import com.circleup.call.entity.CallStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CallSessionRepository extends JpaRepository<CallSession, UUID> {

	List<CallSession> findByGroupIdOrderByCreatedAtDesc(UUID groupId);

	Optional<CallSession> findFirstByGroupIdAndStatus(UUID groupId, CallStatus status);
}
