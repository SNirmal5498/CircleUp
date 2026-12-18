package com.circleup.group_service.exception;

/**
 * Thrown when an invitation is accepted/rejected although it is not in the
 * PENDING state, or by a user who is not the invited person. -> HTTP 409.
 */
public class InvalidInvitationStateException extends RuntimeException {

    public InvalidInvitationStateException(String message) {
        super(message);
    }
}
