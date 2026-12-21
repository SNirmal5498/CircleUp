package com.circleup.group_service.exception;

/** Thrown when an operation would remove, demote, or leave without any active group OWNER. */
public class LastOwnerException extends RuntimeException {
    public LastOwnerException(String message) {
        super(message);
    }
}
