package com.circleup.event.api.dto;

import com.circleup.event.domain.RsvpStatus;
import jakarta.validation.constraints.NotNull;

public record RsvpRequest(

        @NotNull
        RsvpStatus status

) {
}