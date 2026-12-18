package com.circleup.group_service.exception;

/**
 * Thrown when a pending invitation already exists for the invitee, or the
 * invitee is already a member of the group. -> HTTP 409.
 */
public class DuplicateInvitationException extends RuntimeException {

    public DuplicateInvitationException(String message) {
        super(message);
    }
}
