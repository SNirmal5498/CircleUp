package com.circleup.event.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.time.OffsetDateTime;
import java.util.UUID;

public record CreateEventRequest(

        @NotNull
        UUID groupId,

        @NotBlank
        @Size(max = 255)
        String title,

        String description,

        @Size(max = 500)
        String location,

        @NotNull
        OffsetDateTime startTime,

        OffsetDateTime endTime,

        OffsetDateTime rsvpDeadline,

        @Positive
        Integer maxAttendees

) {
}
