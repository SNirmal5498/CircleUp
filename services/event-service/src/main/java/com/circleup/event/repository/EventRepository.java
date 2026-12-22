package com.circleup.event.repository;

import com.circleup.event.domain.Event;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EventRepository extends JpaRepository<Event, UUID> {

    List<Event> findAllByGroupIdOrderByStartTimeAsc(UUID groupId);

    Optional<Event> findByIdAndGroupId(UUID id, UUID groupId);

    List<Event> findAllByCreatedByUserId(UUID userId);
}
