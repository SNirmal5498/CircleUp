package com.circleup.event.client;

public class GroupMembershipUnavailableException extends RuntimeException {

    public GroupMembershipUnavailableException(String message) {
        super(message);
    }

    public GroupMembershipUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
