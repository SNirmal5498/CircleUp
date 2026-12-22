package com.circleup.event.api.dto;

import com.circleup.event.domain.EventStatus;

import java.time.OffsetDateTime;
import java.util.UUID;

public record EventResponse(

        UUID id,

        UUID groupId,

        String title,

        String description,

        String location,

        OffsetDateTime startTime,

        OffsetDateTime endTime,

        OffsetDateTime rsvpDeadline,

        Integer maxAttendees,

        UUID createdByUserId,

        EventStatus status,

        OffsetDateTime createdAt,

        OffsetDateTime updatedAt

) {
}