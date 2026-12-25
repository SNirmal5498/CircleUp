package com.circleup.event.api.dto;

import com.circleup.event.domain.RsvpStatus;

import java.time.OffsetDateTime;
import java.util.UUID;

public record EventRsvpResponse(

        UUID id,

        UUID eventId,

        UUID userId,

        RsvpStatus status,

        OffsetDateTime createdAt,

        OffsetDateTime updatedAt

) {
}