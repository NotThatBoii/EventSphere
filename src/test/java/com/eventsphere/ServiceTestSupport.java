package com.eventsphere;

import com.eventsphere.database.Database;
import com.eventsphere.models.Event;
import com.eventsphere.models.EventStatus;
import com.eventsphere.models.SeatingSection;
import com.eventsphere.models.TicketCategory;
import com.eventsphere.models.Venue;
import com.eventsphere.services.EventService;
import com.eventsphere.services.VenueService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

abstract class ServiceTestSupport {
    static final LocalDateTime START = LocalDateTime.of(2030, 12, 7, 16, 0);
    static final Map<TicketCategory, Long> PRICES = Map.of(
            TicketCategory.VIP, 92_500L,
            TicketCategory.PREMIUM, 71_000L,
            TicketCategory.GENERAL_ADMISSION, 43_350L);

    @TempDir Path temporaryDirectory;
    Database database;
    VenueService venues;
    EventService events;
    Venue venue;

    @BeforeEach
    void initializeDatabase() {
        database = new Database(temporaryDirectory.resolve("test.sqlite"));
        database.initialize();
        venues = new VenueService(database);
        events = new EventService(database);
        venue = venues.save(new Venue(0, "Cebu Campus Auditorium", "Cebu City", 6, 8,
                List.of(new SeatingSection(0, "Left", 1, 4), new SeatingSection(0, "Right", 5, 8))));
    }

    Event activeEvent() {
        return events.save(eventAt(0, venue.id(), START, START.plusHours(2)));
    }

    Event eventAt(long id, long venueId, LocalDateTime start, LocalDateTime end) {
        return new Event(id, "Engineering Research Forum", "Student-led research", "Conference", venueId, "",
                start, end, EventStatus.ACTIVE, PRICES, 0);
    }

    long count(String table) {
        return database.read(connection -> {
            try (var statement = connection.createStatement();
                 var row = statement.executeQuery("SELECT COUNT(*) FROM " + table)) {
                row.next();
                return row.getLong(1);
            }
        });
    }
}
