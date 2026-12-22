package com.circleup.event.repository;

import com.circleup.event.domain.EventRsvp;
import com.circleup.event.domain.RsvpStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EventRsvpRepository extends JpaRepository<EventRsvp, UUID> {

    Optional<EventRsvp> findByEventIdAndUserId(UUID eventId, UUID userId);

    List<EventRsvp> findAllByEventId(UUID eventId);

    List<EventRsvp> findAllByEventIdAndStatus(UUID eventId, RsvpStatus status);

    long countByEventIdAndStatus(UUID eventId, RsvpStatus status);

    boolean existsByEventIdAndUserId(UUID eventId, UUID userId);
}
