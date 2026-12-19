package com.circleup.group_service.web;

import java.time.Instant;
import java.util.List;

/**
 * JSON error envelope returned for every failed request, following the
 * error-response convention proposed in ADR 0001 section 7.2.
 */
public record ErrorResponse(
        Instant timestamp,
        int status,
        String error,
        String code,
        String message,
        String path,
        List<FieldErrorItem> details
) {

    public record FieldErrorItem(String field, String message) {
    }
}
