package com.eventsphere.models;

import java.time.LocalDateTime;
import java.util.Map;

public record Event(long id, String name, String description, String category, long venueId, String venueName,
                    LocalDateTime startsAt, LocalDateTime endsAt, EventStatus status,
                    Map<TicketCategory, Long> prices, int capacity) {
    public Event {
        prices = Map.copyOf(prices);
    }

    @Override
    public String toString() {
        return name;
    }
}
