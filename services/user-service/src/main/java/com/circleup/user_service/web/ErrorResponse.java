package com.circleup.user_service.web;

import java.time.Instant;
import java.util.List;

/**
 * JSON error envelope returned for every failed request.
 *
 * Shape follows the error-response convention proposed in
 * docs/adr/0001-tech-stack-and-conventions.md section 7.2 (still marked
 * PROPOSED team-wide). No stack traces, SQL text or credentials are ever
 * included.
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
