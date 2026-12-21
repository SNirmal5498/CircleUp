package com.circleup.group_service.exception;

/** Thrown when an unsupported group role value is supplied. */
public class InvalidMemberRoleException extends RuntimeException {
    public InvalidMemberRoleException(String role) {
        super("Invalid group role: " + role + ". Allowed values are OWNER, MEMBER.");
    }
}
