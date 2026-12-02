package com.eventsphere.database;

import com.eventsphere.models.Event;
import com.eventsphere.models.EventStatus;
import com.eventsphere.models.SeatingSection;
import com.eventsphere.models.TicketCategory;
import com.eventsphere.models.Venue;
import com.eventsphere.repositories.EventRepository;
import com.eventsphere.repositories.VenueRepository;
import com.eventsphere.services.VenueService;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class DemoData {
    private record SampleEvent(String name, String description, String category,
                               int venueIndex, int offsetDays, int hour, long vip, long premium, long general) {}
    private record SampleSeat(long id, long price) {}

    private static final SampleEvent[] EVENTS = {
        new SampleEvent("Engineering Night 2026", "An evening of engineering exhibits and live performances.",
                "University", 0, 7, 18, 65000, 42000, 25000),
        new SampleEvent("University Music Festival", "Student bands and campus artists take the stage.",
                "Music", 1, 8, 17, 80000, 55000, 30000),
        new SampleEvent("Cebu Tech Summit", "Local makers and engineering teams share working prototypes.",
                "Technology", 0, 12, 9, 90000, 65000, 45000),
        new SampleEvent("Carolinian Talent Showcase", "Campus performers compete in music, dance, and spoken word.",
                "Performing arts", 1, -3, 17, 45000, 30000, 18000),
        new SampleEvent("Computer Engineering Research Conference",
                "Student talks, posters, and project demonstrations.", "Academic", 2, 16, 10, 55000, 38000, 20000)
    };
    private static final String[][] PEOPLE = {
        {"Mika Villanueva", "mika.villanueva@example.com"},
        {"Rafael Abad", "rafael.abad@example.com"},
        {"Isabel Tan", "isabel.tan@example.com"},
        {"Paolo Dela Cruz", "paolo.delacruz@example.com"},
        {"Althea Sarmiento", "althea.sarmiento@example.com"},
        {"Nico Flores", "nico.flores@example.com"},
        {"Jessa Reyes", "jessa.reyes@example.com"},
        {"Liam Arcilla", "liam.arcilla@example.com"},
        {"Sofia Lim", "sofia.lim@example.com"},
        {"Enzo Mercado", "enzo.mercado@example.com"}
    };

    private final Database database;
    private final VenueRepository venues;
    private final EventRepository events;
    private final VenueService venueService;

    public DemoData(Database database) {
        this.database = database;
        venues = new VenueRepository(database);
        events = new EventRepository(database);
        venueService = new VenueService(database);
    }

    public void initializeOnFirstRun() {
        database.write(connection -> {
            ensureRegistry(connection);
            if (getId(connection, "SELECT COUNT(*) FROM app_metadata WHERE key = 'demo_initialized'") == 0) {
                if (getId(connection, "SELECT (SELECT COUNT(*) FROM events) + (SELECT COUNT(*) FROM venues) "
                        + "+ (SELECT COUNT(*) FROM bookings) + (SELECT COUNT(*) FROM customers)") == 0) {
                    seed(connection);
                }
                markInitialized(connection);
            }
            return null;
        });
    }

    public void reset() {
        database.write(connection -> {
            ensureRegistry(connection);
            update(connection, "DELETE FROM bookings WHERE id IN (SELECT booking_id FROM demo_records)");
            update(connection, """
                    DELETE FROM customers
                    WHERE id IN (SELECT customer_id FROM demo_records)
                      AND NOT EXISTS (SELECT 1 FROM bookings WHERE customer_id = customers.id)
                    """);
            update(connection, """
                    DELETE FROM events
                    WHERE id IN (SELECT event_id FROM demo_records)
                      AND NOT EXISTS (SELECT 1 FROM bookings WHERE event_id = events.id)
                    """);
            update(connection, """
                    DELETE FROM venues
                    WHERE id IN (SELECT venue_id FROM demo_records)
                      AND NOT EXISTS (SELECT 1 FROM events WHERE venue_id = venues.id)
                    """);
            seed(connection);
            markInitialized(connection);
            return null;
        });
    }

    private static void ensureRegistry(Connection connection) throws SQLException {
        update(connection, """
                CREATE TABLE IF NOT EXISTS demo_records (
                    slot TEXT PRIMARY KEY,
                    venue_id INTEGER UNIQUE REFERENCES venues(id) ON DELETE CASCADE,
                    event_id INTEGER UNIQUE REFERENCES events(id) ON DELETE CASCADE,
                    customer_id INTEGER UNIQUE REFERENCES customers(id) ON DELETE CASCADE,
                    booking_id INTEGER UNIQUE REFERENCES bookings(id) ON DELETE CASCADE,
                    CHECK ((venue_id IS NOT NULL) + (event_id IS NOT NULL) +
                           (customer_id IS NOT NULL) + (booking_id IS NOT NULL) = 1)
                )
                """);
    }

    private static void markInitialized(Connection connection) throws SQLException {
        update(connection, "INSERT OR IGNORE INTO app_metadata(key, value) VALUES ('demo_initialized', 'true')");
    }

    private void seed(Connection connection) throws SQLException {
        long[] venueIds = {
            ensureVenue(connection, 0, "Mandaue Innovation Auditorium", "Mandaue City, Cebu", 9, 16),
            ensureVenue(connection, 1, "South Campus Performance Hall", "Cebu City, Cebu", 8, 15),
            ensureVenue(connection, 2, "Talamban Engineering Theatre", "Talamban, Cebu City", 7, 12)
        };
        LocalDate today = LocalDate.now();
        long[] eventIds = new long[EVENTS.length];
        for (int i = 0; i < EVENTS.length; i++) {
            SampleEvent sample = EVENTS[i];
            eventIds[i] = ensureEvent(connection, i, sample, venueIds[sample.venueIndex()], today);
        }
        int[] eventOrder = {0, 1, 0, 3, 2, 3, 1, 4, 0, 1};
        int[] offsets = {0, 1, 2, 3, 5, 6, 8, 9, 11, 12};
        int[] groupSizes = {6, 11, 8, 12, 9, 10, 7, 5, 8, 10};
        for (int i = 0; i < PEOPLE.length; i++) {
            int event = eventOrder[i];
            LocalDateTime bookedAt = offsets[i] == 0 ? LocalDateTime.now().minusMinutes(30)
                    : today.minusDays(offsets[i]).atTime(10 + i % 7, 10 + i * 4);
            LocalDateTime checkInTime = event == 3 ? events.find(connection, eventIds[event]).orElseThrow()
                    .startsAt().plusMinutes(10 + i) : null;
            addBooking(connection, i, eventIds[event], bookedAt, groupSizes[i], checkInTime, true, false);
        }
        // A few uncollected or canceled bookings exercise the reports and validation screens.
        addBooking(connection, 8, eventIds[2], today.minusDays(2).atTime(14, 15), 3, null, false, false);
        addBooking(connection, 9, eventIds[4], today.minusDays(4).atTime(13, 25), 3, null, true, true);
    }

    private long ensureVenue(Connection connection, int index, String baseName, String location, int rows, int seats)
            throws SQLException {
        String slot = "venue:" + index;
        long tracked = getId(connection, "SELECT venue_id FROM demo_records WHERE slot = ?", slot);
        if (tracked > 0) {
            return tracked;
        }
        String name = baseName;
        for (int count = 1; venues.nameInUse(connection, name, 0); count++) {
            name = baseName + " (Sample " + count + ")";
        }
        int centerStart = seats / 3 + 1;
        int rightStart = seats - seats / 3 + 1;
        List<SeatingSection> sections = List.of(new SeatingSection(0, "Left", 1, centerStart - 1),
                new SeatingSection(0, "Center", centerStart, rightStart - 1),
                new SeatingSection(0, "Right", rightStart, seats));
        Venue draft = new Venue(0, name, location, rows, seats, sections);
        long id = venues.insert(connection, draft);
        Venue saved = new Venue(id, name, location, rows, seats, sections);
        venues.replaceLayout(connection, saved, venueService.preview(saved));
        update(connection, "INSERT INTO demo_records(slot, venue_id) VALUES (?, ?)", slot, id);
        return id;
    }

    private long ensureEvent(Connection connection, int index, SampleEvent sample, long venueId, LocalDate today)
            throws SQLException {
        String slot = "event:" + index;
        long tracked = getId(connection, "SELECT event_id FROM demo_records WHERE slot = ?", slot);
        if (tracked > 0) {
            return tracked;
        }
        Map<TicketCategory, Long> prices = Map.of(TicketCategory.VIP, sample.vip(),
                TicketCategory.PREMIUM, sample.premium(), TicketCategory.GENERAL_ADMISSION, sample.general());
        LocalDateTime start = today.plusDays(sample.offsetDays()).atTime(sample.hour(), 0);
        EventStatus status = sample.offsetDays() < 0 ? EventStatus.COMPLETED : EventStatus.ACTIVE;
        Event draft = new Event(0, sample.name(), sample.description(), sample.category(), venueId, "",
                start, start.plusHours(3), status, prices, 0);
        while (events.conflicts(connection, draft)) {
            start = start.plusDays(sample.offsetDays() < 0 ? -1 : 1);
            draft = new Event(0, sample.name(), sample.description(), sample.category(), venueId, "",
                    start, start.plusHours(3), status, prices, 0);
        }
        long id = events.insert(connection, draft);
        events.replacePrices(connection, id, prices);
        events.replaceInventory(connection, id, venueId);
        update(connection, "INSERT INTO demo_records(slot, event_id) VALUES (?, ?)", slot, id);
        return id;
    }

    private void addBooking(Connection connection, int person, long event, LocalDateTime bookedAt, int size,
                            LocalDateTime checkInTime, boolean paid, boolean canceled) throws SQLException {
        if (getId(connection, "SELECT COUNT(*) FROM events WHERE id = ? AND status IN ('ACTIVE','COMPLETED')",
                event) == 0) {
            return;
        }
        List<SampleSeat> seats = availableSeats(connection, event, person, size);
        if (seats.size() < size) {
            return;
        }
        String customerSlot = "customer:" + person;
        long customer = getId(connection, "SELECT customer_id FROM demo_records WHERE slot = ?", customerSlot);
        if (customer == 0) {
            customer = getId(connection, """
                    INSERT INTO customers(name, email, phone) VALUES (?, ?, ?) RETURNING id
                    """, PEOPLE[person][0], PEOPLE[person][1], String.format("09XX-XXX-%04d", 2460 + person));
            update(connection, "INSERT INTO demo_records(slot, customer_id) VALUES (?, ?)", customerSlot, customer);
        }
        String bookingRef = "ES-DEMO-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(java.util.Locale.ROOT);
        long booking = getId(connection, """
                INSERT INTO bookings(reference, event_id, customer_id, booked_at, status, payment_status, total_centavos)
                VALUES (?, ?, ?, ?, ?, ?, ?) RETURNING id
                """, bookingRef, event, customer, Database.timestamp(bookedAt),
                canceled ? "CANCELLED" : "CONFIRMED", paid ? "PAID" : "PENDING",
                seats.stream().mapToLong(SampleSeat::price).sum());
        update(connection, "INSERT INTO demo_records(slot, booking_id) VALUES (?, ?)",
                "booking:" + person + ":" + size, booking);
        for (int i = 0; i < seats.size(); i++) {
            SampleSeat seat = seats.get(i);
            boolean attended = checkInTime != null && i % 5 != 0 && !canceled;
            String ticket = "TKT-DEMO-" + UUID.randomUUID().toString().toUpperCase(java.util.Locale.ROOT);
            update(connection, """
                    INSERT INTO booking_seats(booking_id, event_id, seat_id, price_centavos, released)
                    VALUES (?, ?, ?, ?, ?)
                    """, booking, event, seat.id(), seat.price(), canceled ? 1 : 0);
            update(connection, "INSERT INTO tickets(id, booking_id, seat_id, status) VALUES (?, ?, ?, ?)",
                    ticket, booking, seat.id(), canceled ? "CANCELLED" : attended ? "CHECKED_IN" : "VALID");
            if (attended) {
                update(connection, "INSERT INTO check_ins(ticket_id, checked_in_at) VALUES (?, ?)",
                        ticket, Database.timestamp(checkInTime));
            }
        }
    }

    private static List<SampleSeat> availableSeats(Connection connection, long event, int sample, int size)
            throws SQLException {
        String category = TicketCategory.values()[sample % TicketCategory.values().length].name();
        try (var query = prepare(connection, """
                SELECT s.id, ep.price_centavos
                FROM event_seats es JOIN venue_seats s ON s.id = es.seat_id
                JOIN event_prices ep ON ep.event_id = es.event_id AND ep.category = s.category
                WHERE es.event_id = ? AND NOT EXISTS (
                    SELECT 1 FROM booking_seats bs
                    WHERE bs.event_id = es.event_id AND bs.seat_id = es.seat_id AND bs.released = 0
                )
                ORDER BY s.category = ? DESC, (s.seat_number + s.row_number * 2 + ?) % 7, s.id
                LIMIT ?
                """, event, category, sample, size);
             var rows = query.executeQuery()) {
            List<SampleSeat> result = new ArrayList<>();
            while (rows.next()) {
                result.add(new SampleSeat(rows.getLong(1), rows.getLong(2)));
            }
            return result;
        }
    }

    private static long getId(Connection connection, String sql, Object... args) throws SQLException {
        try (var statement = prepare(connection, sql, args); var result = statement.executeQuery()) {
            return result.next() ? result.getLong(1) : 0;
        }
    }

    private static void update(Connection connection, String sql, Object... args) throws SQLException {
        try (var statement = prepare(connection, sql, args)) {
            statement.executeUpdate();
        }
    }

    private static PreparedStatement prepare(Connection connection, String sql, Object... args) throws SQLException {
        PreparedStatement statement = connection.prepareStatement(sql);
        try {
            for (int i = 0; i < args.length; i++) {
                statement.setObject(i + 1, args[i]);
            }
            return statement;
        } catch (SQLException exception) {
            statement.close();
            throw exception;
        }
    }
}
