package com.eventsphere.models;

public record CheckInResult(Status status, String message) {
    public enum Status {
        VALID, INVALID, CANCELLED, ALREADY_USED, EVENT_MISMATCH, CHECKED_IN
    }
}
