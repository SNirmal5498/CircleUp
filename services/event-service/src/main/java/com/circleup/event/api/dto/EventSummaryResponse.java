package com.circleup.event.api.dto;

import com.circleup.event.domain.EventStatus;

import java.time.OffsetDateTime;
import java.util.UUID;

public record EventSummaryResponse(

        UUID id,

        UUID groupId,

        String title,

        String location,

        OffsetDateTime startTime,

        OffsetDateTime endTime,

        Integer maxAttendees,

        EventStatus status

) {
}