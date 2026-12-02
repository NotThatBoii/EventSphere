package com.eventsphere.models;

import java.util.Locale;

public enum SeatStatus {
    AVAILABLE, RESERVED, CHECKED_IN;

    @Override
    public String toString() {
        String words = name().toLowerCase(Locale.ROOT).replace('_', ' ');
        return Character.toUpperCase(words.charAt(0)) + words.substring(1);
    }
}
