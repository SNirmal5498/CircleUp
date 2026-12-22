package com.circleup.group_service.exception;

/** Thrown when the target user is not a member of the specified group. */
public class MemberNotFoundException extends RuntimeException {
    public MemberNotFoundException(String groupId, String userId) {
        super("User " + userId + " is not a member of group " + groupId);
    }
}
