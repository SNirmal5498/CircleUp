package com.circleup.group_service.exception;

/** Thrown when a group lookup targets an unknown groupId. -> HTTP 404 */
public class GroupNotFoundException extends RuntimeException {

    public GroupNotFoundException(String groupId) {
        super("Group not found: " + groupId);
    }
}
