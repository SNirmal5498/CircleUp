package com.circleup.group_service.exception;

/** Thrown when an invitation lookup targets an unknown invitationId. -> HTTP 404 */
public class InvitationNotFoundException extends RuntimeException {

    public InvitationNotFoundException(String invitationId) {
        super("Invitation not found: " + invitationId);
    }
}
