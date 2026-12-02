package com.eventsphere.models;

import java.time.LocalDateTime;
import java.util.Objects;

public abstract class Ticket {
    private final Details details;

    protected Ticket(Details details) {
        this.details = Objects.requireNonNull(details);
    }

    public final String id() { return details.id(); }
    public final String eventName() { return details.eventName(); }
    public final LocalDateTime startsAt() { return details.startsAt(); }
    public final String venueName() { return details.venueName(); }
    public final String customerName() { return details.customerName(); }
    public final String seatLabel() { return details.seatLabel(); }
    public final long priceCentavos() { return details.priceCentavos(); }
    public final TicketStatus status() { return details.status(); }

    public abstract TicketCategory category();

    public record Details(String id, String eventName, LocalDateTime startsAt, String venueName, String customerName,
                          String seatLabel, long priceCentavos, TicketStatus status) {
        public Details {
            Objects.requireNonNull(id);
            Objects.requireNonNull(eventName);
            Objects.requireNonNull(startsAt);
            Objects.requireNonNull(venueName);
            Objects.requireNonNull(customerName);
            Objects.requireNonNull(seatLabel);
            Objects.requireNonNull(status);
            if (priceCentavos < 0) {
                throw new IllegalArgumentException("A ticket price cannot be negative.");
            }
        }
    }
}
