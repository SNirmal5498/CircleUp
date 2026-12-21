package com.circleup.group_service.exception;

/** Thrown when attempting a mutation on an archived group. */
public class GroupArchivedException extends RuntimeException {
    public GroupArchivedException(String groupId) {
        super("Group is archived and cannot be modified: " + groupId);
    }
}
