package com.circleup.group_service.web;

import java.time.Instant;
import java.util.List;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.circleup.group_service.exception.DuplicateInvitationException;
import com.circleup.group_service.exception.GroupArchivedException;
import com.circleup.group_service.exception.GroupNotFoundException;
import com.circleup.group_service.exception.GroupOperationForbiddenException;
import com.circleup.group_service.exception.InvalidInvitationStateException;
import com.circleup.group_service.exception.InvalidMemberRoleException;
import com.circleup.group_service.exception.InvitationNotFoundException;
import com.circleup.group_service.exception.LastOwnerException;
import com.circleup.group_service.exception.MemberNotFoundException;
import com.circleup.group_service.exception.UserServiceUnavailableException;
import com.circleup.group_service.security.CorrelationIdFilter;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Translates domain exceptions to ADR 0001 JSON error responses with correlationId.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(GroupNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleGroupNotFound(GroupNotFoundException ex,
            HttpServletRequest request) {
        return build(HttpStatus.NOT_FOUND, "GROUP_NOT_FOUND", ex.getMessage(), request, List.of());
    }

    @ExceptionHandler(InvitationNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleInvitationNotFound(InvitationNotFoundException ex,
            HttpServletRequest request) {
        return build(HttpStatus.NOT_FOUND, "INVITATION_NOT_FOUND", ex.getMessage(), request, List.of());
    }

    @ExceptionHandler(MemberNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleMemberNotFound(MemberNotFoundException ex,
            HttpServletRequest request) {
        return build(HttpStatus.NOT_FOUND, "MEMBER_NOT_FOUND", ex.getMessage(), request, List.of());
    }

    @ExceptionHandler(GroupOperationForbiddenException.class)
    public ResponseEntity<ErrorResponse> handleForbidden(GroupOperationForbiddenException ex,
            HttpServletRequest request) {
        return build(HttpStatus.FORBIDDEN, "GROUP_OPERATION_FORBIDDEN", ex.getMessage(), request, List.of());
    }

    @ExceptionHandler(GroupArchivedException.class)
    public ResponseEntity<ErrorResponse> handleArchived(GroupArchivedException ex,
            HttpServletRequest request) {
        return build(HttpStatus.CONFLICT, "GROUP_ARCHIVED", ex.getMessage(), request, List.of());
    }

    @ExceptionHandler(LastOwnerException.class)
    public ResponseEntity<ErrorResponse> handleLastOwner(LastOwnerException ex,
            HttpServletRequest request) {
        return build(HttpStatus.CONFLICT, "LAST_OWNER_PROTECTED", ex.getMessage(), request, List.of());
    }

    @ExceptionHandler({ InvalidInvitationStateException.class, DuplicateInvitationException.class })
    public ResponseEntity<ErrorResponse> handleConflict(RuntimeException ex,
            HttpServletRequest request) {
        String code = ex instanceof InvalidInvitationStateException
                ? "INVALID_INVITATION_STATE"
                : "DUPLICATE_INVITATION";
        return build(HttpStatus.CONFLICT, code, ex.getMessage(), request, List.of());
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ErrorResponse> handleDataIntegrity(DataIntegrityViolationException ex,
            HttpServletRequest request) {
        return build(HttpStatus.CONFLICT, "DATA_CONFLICT",
                "The request conflicts with an existing resource or constraint.", request, List.of());
    }

    @ExceptionHandler({ InvalidMemberRoleException.class, IllegalArgumentException.class })
    public ResponseEntity<ErrorResponse> handleBadRequest(RuntimeException ex,
            HttpServletRequest request) {
        String code = ex instanceof InvalidMemberRoleException ? "INVALID_MEMBER_ROLE" : "BAD_REQUEST";
        return build(HttpStatus.BAD_REQUEST, code, ex.getMessage(), request, List.of());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidation(MethodArgumentNotValidException ex,
            HttpServletRequest request) {
        List<ErrorResponse.FieldErrorItem> details = ex.getBindingResult().getFieldErrors().stream()
                .map(error -> new ErrorResponse.FieldErrorItem(error.getField(), error.getDefaultMessage()))
                .toList();
        return build(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                "Request validation failed.", request, details);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponse> handleUnreadableBody(HttpMessageNotReadableException ex,
            HttpServletRequest request) {
        return build(HttpStatus.BAD_REQUEST, "INVALID_REQUEST_BODY",
                "Request body is missing or not valid JSON.", request, List.of());
    }

    @ExceptionHandler(UserServiceUnavailableException.class)
    public ResponseEntity<ErrorResponse> handleUserServiceUnavailable(UserServiceUnavailableException ex,
            HttpServletRequest request) {
        return build(HttpStatus.SERVICE_UNAVAILABLE, "USER_SERVICE_UNAVAILABLE", ex.getMessage(),
                request, List.of());
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleUnexpected(Exception ex, HttpServletRequest request) {
        return build(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR",
                "An unexpected error occurred.", request, List.of());
    }

    private ResponseEntity<ErrorResponse> build(HttpStatus status, String code, String message,
            HttpServletRequest request, List<ErrorResponse.FieldErrorItem> details) {
        String path = request != null ? request.getRequestURI() : "unknown";
        String correlationId = CorrelationIdFilter.resolveFromRequest(request);
        ErrorResponse body = new ErrorResponse(Instant.now(), status.value(),
                status.getReasonPhrase(), code, message, path, details, correlationId);
        return ResponseEntity.status(status).body(body);
    }
}
