package com.circleup.event.service;

public class EventAccessDeniedException extends RuntimeException {

    public EventAccessDeniedException(String message) {
        super(message);
    }
}
