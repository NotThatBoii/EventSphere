package com.eventsphere.services;

import com.eventsphere.database.Database;
import com.eventsphere.exceptions.AppException;
import com.eventsphere.models.Event;
import com.eventsphere.models.EventStatus;
import com.eventsphere.models.TicketCategory;
import com.eventsphere.repositories.BookingRepository;
import com.eventsphere.repositories.EventRepository;
import com.eventsphere.repositories.VenueRepository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public final class EventService {
    private final Database database;
    private final EventRepository events;
    private final VenueRepository venues;
    private final BookingRepository bookings;
    private final PricingService pricing = new PricingService();

    public EventService(Database database) {
        this.database = database;
        events = new EventRepository(database);
        venues = new VenueRepository(database);
        bookings = new BookingRepository(database);
    }

    public List<Event> list() {
        return events.list();
    }

    public Optional<Event> find(long id) {
        return events.find(id);
    }

    public Event save(Event input) {
        Event event = validate(input);
        return database.write(connection -> {
            venues.find(connection, event.venueId())
                    .orElseThrow(() -> new AppException("Select an existing venue."));
            long id = event.id();
            Event existing = id == 0 ? null : events.find(connection, id)
                    .orElseThrow(() -> new AppException("This event no longer exists."));
            if (existing != null && existing.status() == EventStatus.CANCELLED) {
                throw new AppException("Cancelled events are kept as a historical record.");
            }
            if (events.conflicts(connection, event)) {
                throw new AppException("The venue has another event scheduled during these hours.");
            }
            boolean replaceInventory = existing == null || existing.venueId() != event.venueId();
            if (existing != null && events.hasBookings(connection, id)) {
                if (replaceInventory) {
                    throw new AppException("An event with booking history cannot move to a different venue.");
                }
                if (event.status() == EventStatus.DRAFT) {
                    throw new AppException("An event with booking history cannot be moved to Draft.");
                }
            }
            if (existing == null) {
                id = events.insert(connection, event);
            } else {
                events.update(connection, event);
            }
            if (replaceInventory) {
                events.replaceInventory(connection, id, event.venueId());
            }
            events.replacePrices(connection, id, event.prices());
            return events.find(connection, id).orElseThrow();
        });
    }

    public void cancel(long id) {
        database.write(connection -> {
            Event event = events.find(connection, id)
                    .orElseThrow(() -> new AppException("This event no longer exists."));
            if (event.status() == EventStatus.COMPLETED) {
                throw new AppException("Completed events are kept as a historical record.");
            }
            if (event.status() != EventStatus.CANCELLED) {
                bookings.cancelForEvent(connection, id);
                events.cancel(connection, id);
            }
            return null;
        });
    }

    public void delete(long id) {
        database.write(connection -> {
            if (events.find(connection, id).isEmpty()) {
                throw new AppException("This event no longer exists.");
            }
            if (events.hasBookings(connection, id)) {
                throw new AppException("Cancel this event to preserve its booking and ticket history.");
            }
            events.delete(connection, id);
            return null;
        });
    }

    private Event validate(Event event) {
        if (event.name() == null || event.name().isBlank()) {
            throw new AppException("Enter an event name.");
        }
        if (event.category() == null || event.category().isBlank()) {
            throw new AppException("Enter an event category.");
        }
        if (event.startsAt() == null || event.endsAt() == null) {
            throw new AppException("Enter a start date and an end date.");
        }
        LocalDateTime starts = event.startsAt().withNano(0);
        LocalDateTime ends = event.endsAt().withNano(0);
        if (!ends.isAfter(starts) || starts.getYear() < 1 || ends.getYear() > 9999) {
            throw new AppException("The event must end after it starts and use a four-digit year.");
        }
        if (event.status() == null || event.status() == EventStatus.CANCELLED) {
            throw new AppException("Choose an event status or use the cancellation action.");
        }
        for (TicketCategory category : TicketCategory.values()) {
            pricing.price(category, event.prices());
        }
        return new Event(event.id(), event.name().trim(), event.description() == null ? "" : event.description().trim(),
                event.category().trim(), event.venueId(), event.venueName(), starts, ends, event.status(),
                event.prices(), event.capacity());
    }
}
