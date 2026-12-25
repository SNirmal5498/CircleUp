package com.circleup.event.api.dto;

import java.time.OffsetDateTime;
import java.util.List;

public record ApiErrorResponse(

        OffsetDateTime timestamp,

        int status,

        String error,

        String message,

        String path,

        List<ApiErrorDetail> details

) {
}