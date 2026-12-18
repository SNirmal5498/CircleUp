package com.circleup.group_service.exception;

/**
 * Thrown when a caller attempts a group operation reserved for the group
 * owner (update group, invite members) without being the owner. -> HTTP 403.
 *
 * IMPORTANT: until the Auth Service JWT contract exists, "caller" identity is
 * an unverified request payload value; see SecurityConfig for the documented
 * integration point that will make this enforcement cryptographic.
 */
public class GroupOperationForbiddenException extends RuntimeException {

    public GroupOperationForbiddenException(String message) {
        super(message);
    }
}
