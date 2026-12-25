package com.circleup.event.service;

import com.circleup.event.api.dto.CreateEventRequest;
import com.circleup.event.api.dto.EventResponse;
import com.circleup.event.api.dto.EventSummaryResponse;
import com.circleup.event.api.dto.UpdateEventRequest;
import com.circleup.event.domain.Event;
import com.circleup.event.domain.EventStatus;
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
public class EventService {

    private final EventRepository eventRepository;
    private final EventRsvpRepository eventRsvpRepository;
    private final EventAccessPolicy eventAccessPolicy;

    public EventService(
            EventRepository eventRepository,
            EventRsvpRepository eventRsvpRepository,
            EventAccessPolicy eventAccessPolicy
    ) {
        this.eventRepository = eventRepository;
        this.eventRsvpRepository = eventRsvpRepository;
        this.eventAccessPolicy = eventAccessPolicy;
    }

    public EventResponse createEvent(
            UUID actorUserId,
            CreateEventRequest request
    ) {
        eventAccessPolicy.assertCanAccessGroup(
                actorUserId,
                request.groupId()
        );

        validateSchedule(
                request.startTime(),
                request.endTime(),
                request.rsvpDeadline()
        );

        OffsetDateTime now = OffsetDateTime.now();

        Event event = new Event(
                UUID.randomUUID(),
                request.groupId(),
                request.title().trim(),
                request.description(),
                request.location(),
                request.startTime(),
                request.endTime(),
                request.rsvpDeadline(),
                request.maxAttendees(),
                actorUserId,
                now,
                now
        );

        return toEventResponse(eventRepository.save(event));
    }

    @Transactional(readOnly = true)
    public List<EventSummaryResponse> getGroupEvents(
            UUID actorUserId,
            UUID groupId
    ) {
        eventAccessPolicy.assertCanAccessGroup(actorUserId, groupId);

        return eventRepository
                .findAllByGroupIdOrderByStartTimeAsc(groupId)
                .stream()
                .map(this::toSummaryResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public EventResponse getEvent(
            UUID actorUserId,
            UUID eventId
    ) {
        Event event = findEvent(eventId);

        eventAccessPolicy.assertCanAccessGroup(
                actorUserId,
                event.getGroupId()
        );

        return toEventResponse(event);
    }

    public EventResponse updateEvent(
            UUID actorUserId,
            UUID eventId,
            UpdateEventRequest request
    ) {
        Event event = eventRepository.findByIdForUpdate(eventId)
                .orElseThrow(() -> new EventNotFoundException("Event not found: " + eventId));

        eventAccessPolicy.assertCanManageEvent(
                actorUserId,
                event.getGroupId(),
                event.getCreatedByUserId()
        );

        if (event.getStatus() == EventStatus.CANCELLED) {
            throw new EventRuleException(
                    "A cancelled event cannot be updated."
            );
        }

        validateSchedule(
                request.startTime(),
                request.endTime(),
                request.rsvpDeadline()
        );

        if (request.maxAttendees() != null) {
            long goingCount = eventRsvpRepository.countByEventIdAndStatus(eventId, RsvpStatus.GOING);
            if (request.maxAttendees() < goingCount) {
                throw new EventConflictException(
                        "Maximum attendees (" + request.maxAttendees()
                                + ") cannot be less than current confirmed GOING RSVPs (" + goingCount + ")."
                );
            }
        }

        event.updateDetails(
                request.title().trim(),
                request.description(),
                request.location(),
                request.startTime(),
                request.endTime(),
                request.rsvpDeadline(),
                request.maxAttendees()
        );

        event.updateUpdatedAt(OffsetDateTime.now());

        return toEventResponse(eventRepository.save(event));
    }

    public EventResponse cancelEvent(
            UUID actorUserId,
            UUID eventId
    ) {
        Event event = findEvent(eventId);

        eventAccessPolicy.assertCanManageEvent(
                actorUserId,
                event.getGroupId(),
                event.getCreatedByUserId()
        );

        if (event.getStatus() == EventStatus.CANCELLED) {
            throw new EventConflictException(
                    "This event is already cancelled."
            );
        }

        event.cancel();
        event.updateUpdatedAt(OffsetDateTime.now());

        return toEventResponse(eventRepository.save(event));
    }

    private Event findEvent(UUID eventId) {
        return eventRepository.findById(eventId)
                .orElseThrow(() -> new EventNotFoundException(
                        "Event not found: " + eventId
                ));
    }

    private void validateSchedule(
            OffsetDateTime startTime,
            OffsetDateTime endTime,
            OffsetDateTime rsvpDeadline
    ) {
        OffsetDateTime now = OffsetDateTime.now();

        if (!startTime.isAfter(now)) {
            throw new EventRuleException(
                    "Event start time must be in the future."
            );
        }

        if (endTime != null && !endTime.isAfter(startTime)) {
            throw new EventRuleException(
                    "Event end time must be after its start time."
            );
        }

        if (rsvpDeadline != null
                && !rsvpDeadline.isBefore(startTime)) {
            throw new EventRuleException(
                    "RSVP deadline must be before the event start time."
            );
        }
    }

    private EventResponse toEventResponse(Event event) {
        return new EventResponse(
                event.getId(),
                event.getGroupId(),
                event.getTitle(),
                event.getDescription(),
                event.getLocation(),
                event.getStartTime(),
                event.getEndTime(),
                event.getRsvpDeadline(),
                event.getMaxAttendees(),
                event.getCreatedByUserId(),
                event.getStatus(),
                event.getCreatedAt(),
                event.getUpdatedAt()
        );
    }

    private EventSummaryResponse toSummaryResponse(Event event) {
        return new EventSummaryResponse(
                event.getId(),
                event.getGroupId(),
                event.getTitle(),
                event.getLocation(),
                event.getStartTime(),
                event.getEndTime(),
                event.getMaxAttendees(),
                event.getStatus()
        );
    }
}
