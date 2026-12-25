package com.circleup.event.service;

import com.circleup.event.api.dto.EventRsvpResponse;
import com.circleup.event.api.dto.RsvpRequest;
import com.circleup.event.domain.Event;
import com.circleup.event.domain.EventStatus;
import com.circleup.event.domain.EventRsvp;
import com.circleup.event.domain.RsvpStatus;
import com.circleup.event.repository.EventRepository;
import com.circleup.event.repository.EventRsvpRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Service
@Transactional
public class EventRsvpService {

    private final EventRepository eventRepository;
    private final EventRsvpRepository eventRsvpRepository;
    private final EventAccessPolicy eventAccessPolicy;

    public EventRsvpService(
            EventRepository eventRepository,
            EventRsvpRepository eventRsvpRepository,
            EventAccessPolicy eventAccessPolicy
    ) {
        this.eventRepository = eventRepository;
        this.eventRsvpRepository = eventRsvpRepository;
        this.eventAccessPolicy = eventAccessPolicy;
    }

    public EventRsvpResponse submitRsvp(
            UUID actorUserId,
            UUID eventId,
            RsvpRequest request
    ) {
        Event event = eventRepository.findByIdForUpdate(eventId)
                .orElseThrow(() -> new EventNotFoundException("Event not found: " + eventId));

        eventAccessPolicy.assertCanAccessGroup(
                actorUserId,
                event.getGroupId()
        );

        validateRsvpAllowed(event);

        RsvpStatus requestedStatus = request.status();

        EventRsvp existingRsvp = eventRsvpRepository
                .findByEventIdAndUserId(eventId, actorUserId)
                .orElse(null);

        boolean isNewGoingRsvp =
                requestedStatus == RsvpStatus.GOING
                && (existingRsvp == null
                || existingRsvp.getStatus() != RsvpStatus.GOING);

        if (isNewGoingRsvp) {
            validateAttendeeCapacity(event);
        }

        OffsetDateTime now = OffsetDateTime.now();

        if (existingRsvp != null) {
            existingRsvp.updateStatus(requestedStatus, now);

            return toResponse(
                    eventRsvpRepository.save(existingRsvp)
            );
        }

        EventRsvp newRsvp = new EventRsvp(
                UUID.randomUUID(),
                eventId,
                actorUserId,
                requestedStatus,
                now,
                now
        );

        return toResponse(
                eventRsvpRepository.save(newRsvp)
        );
    }

    @Transactional(readOnly = true)
    public List<EventRsvpResponse> getEventRsvps(
            UUID actorUserId,
            UUID eventId
    ) {
        Event event = findEvent(eventId);

        eventAccessPolicy.assertCanAccessGroup(
                actorUserId,
                event.getGroupId()
        );

        return eventRsvpRepository.findAllByEventId(eventId)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public EventRsvpResponse getMyRsvp(
            UUID actorUserId,
            UUID eventId
    ) {
        Event event = findEvent(eventId);

        eventAccessPolicy.assertCanAccessGroup(
                actorUserId,
                event.getGroupId()
        );

        return eventRsvpRepository
                .findByEventIdAndUserId(eventId, actorUserId)
                .map(this::toResponse)
                .orElseThrow(() -> new EventNotFoundException(
                        "RSVP not found for this user and event."
                ));
    }

    private Event findEvent(UUID eventId) {
        return eventRepository.findById(eventId)
                .orElseThrow(() -> new EventNotFoundException(
                        "Event not found: " + eventId
                ));
    }

    private void validateRsvpAllowed(Event event) {
        if (event.getStatus() == EventStatus.CANCELLED) {
            throw new EventRuleException(
                    "Cannot RSVP to a cancelled event."
            );
        }

        OffsetDateTime now = OffsetDateTime.now();

        if (!event.getStartTime().isAfter(now)) {
            throw new EventRuleException(
                    "Cannot RSVP to an event that has already started."
            );
        }

        if (event.getRsvpDeadline() != null
                && now.isAfter(event.getRsvpDeadline())) {
            throw new EventRuleException(
                    "The RSVP deadline has passed."
            );
        }
    }

    private void validateAttendeeCapacity(Event event) {
        Integer maxAttendees = event.getMaxAttendees();

        if (maxAttendees == null) {
            return;
        }

        long goingCount = eventRsvpRepository
                .countByEventIdAndStatus(
                        event.getId(),
                        RsvpStatus.GOING
                );

        if (goingCount >= maxAttendees) {
            throw new EventConflictException(
                    "This event has reached its maximum attendee capacity."
            );
        }
    }

    private EventRsvpResponse toResponse(EventRsvp rsvp) {
        return new EventRsvpResponse(
                rsvp.getId(),
                rsvp.getEventId(),
                rsvp.getUserId(),
                rsvp.getStatus(),
                rsvp.getCreatedAt(),
                rsvp.getUpdatedAt()
        );
    }
}
