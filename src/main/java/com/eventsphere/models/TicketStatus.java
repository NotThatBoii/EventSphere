package com.eventsphere.models;

import java.util.Locale;

public enum TicketStatus {
    VALID, CHECKED_IN, CANCELLED;

    @Override
    public String toString() {
        String words = name().toLowerCase(Locale.ROOT).replace('_', ' ');
        return Character.toUpperCase(words.charAt(0)) + words.substring(1);
    }
}
