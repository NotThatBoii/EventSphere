package com.eventsphere.repositories;

import com.eventsphere.database.Database;
import com.eventsphere.interfaces.Repository;
import com.eventsphere.models.Event;
import com.eventsphere.models.EventStatus;
import com.eventsphere.models.TicketCategory;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public final class EventRepository implements Repository<Event> {
    private static final String EVENT_COLUMNS = """
            SELECT e.*, v.name AS venue_name,
                   (SELECT COUNT(*) FROM event_seats s WHERE s.event_id = e.id) AS capacity
            FROM events e JOIN venues v ON v.id = e.venue_id
            """;
    private final Database database;

    public EventRepository(Database database) {
        this.database = database;
    }

    @Override
    public List<Event> list() {
        return database.read(connection -> Jdbc.query(connection, EVENT_COLUMNS + " ORDER BY e.starts_at, e.id",
                row -> mapEvent(connection, row)));
    }

    @Override
    public Optional<Event> find(long id) {
        return database.read(connection -> find(connection, id));
    }

    public Optional<Event> find(Connection connection, long id) throws SQLException {
        return Jdbc.one(connection, EVENT_COLUMNS + " WHERE e.id = ?", row -> mapEvent(connection, row), id);
    }

    public boolean conflicts(Connection connection, Event event) throws SQLException {
        return Jdbc.exists(connection, """
                SELECT 1 FROM events
                WHERE venue_id = ? AND id <> ? AND status <> 'CANCELLED'
                  AND starts_at < ? AND ends_at > ?
                """, event.venueId(), event.id(), Database.timestamp(event.endsAt()),
                Database.timestamp(event.startsAt()));
    }

    public boolean hasBookings(Connection connection, long id) throws SQLException {
        return Jdbc.exists(connection, "SELECT 1 FROM bookings WHERE event_id = ?", id);
    }

    public long insert(Connection connection, Event event) throws SQLException {
        return Jdbc.insert(connection, """
                INSERT INTO events(name, description, category, venue_id, starts_at, ends_at, status)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, event.name(), event.description(), event.category(), event.venueId(),
                Database.timestamp(event.startsAt()), Database.timestamp(event.endsAt()), event.status().name());
    }

    public void update(Connection connection, Event event) throws SQLException {
        Jdbc.update(connection, """
                UPDATE events SET name = ?, description = ?, category = ?, venue_id = ?,
                                  starts_at = ?, ends_at = ?, status = ?
                WHERE id = ?
                """, event.name(), event.description(), event.category(), event.venueId(),
                Database.timestamp(event.startsAt()), Database.timestamp(event.endsAt()),
                event.status().name(), event.id());
    }

    public void replaceInventory(Connection connection, long eventId, long venueId) throws SQLException {
        Jdbc.update(connection, "DELETE FROM event_seats WHERE event_id = ?", eventId);
        Jdbc.update(connection, """
                INSERT INTO event_seats(event_id, seat_id)
                SELECT ?, id FROM venue_seats WHERE venue_id = ?
                """, eventId, venueId);
    }

    public void replacePrices(Connection connection, long eventId, Map<TicketCategory, Long> prices)
            throws SQLException {
        for (Map.Entry<TicketCategory, Long> rate : prices.entrySet()) {
            Jdbc.update(connection, """
                    INSERT INTO event_prices(event_id, category, price_centavos) VALUES (?, ?, ?)
                    ON CONFLICT(event_id, category) DO UPDATE SET price_centavos = excluded.price_centavos
                    """, eventId, rate.getKey().name(), rate.getValue());
        }
    }

    public void cancel(Connection connection, long eventId) throws SQLException {
        Jdbc.update(connection, "UPDATE events SET status = 'CANCELLED' WHERE id = ?", eventId);
    }

    public void delete(Connection connection, long id) throws SQLException {
        Jdbc.update(connection, "DELETE FROM events WHERE id = ?", id);
    }

    private Event mapEvent(Connection connection, ResultSet row) throws SQLException {
        long id = row.getLong("id");
        Map<TicketCategory, Long> prices = new EnumMap<>(TicketCategory.class);
        Jdbc.query(connection, "SELECT category, price_centavos FROM event_prices WHERE event_id = ?",
                price -> Map.entry(TicketCategory.valueOf(price.getString("category")),
                        price.getLong("price_centavos")), id).forEach(rate -> prices.put(rate.getKey(), rate.getValue()));
        return new Event(id, row.getString("name"), row.getString("description"), row.getString("category"),
                row.getLong("venue_id"), row.getString("venue_name"), LocalDateTime.parse(row.getString("starts_at")),
                LocalDateTime.parse(row.getString("ends_at")), EventStatus.valueOf(row.getString("status")), prices,
                row.getInt("capacity"));
    }
}
