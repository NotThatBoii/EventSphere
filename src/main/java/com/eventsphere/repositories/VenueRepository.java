package com.eventsphere.repositories;

import com.eventsphere.database.Database;
import com.eventsphere.interfaces.Repository;
import com.eventsphere.models.Seat;
import com.eventsphere.models.SeatingSection;
import com.eventsphere.models.SeatStatus;
import com.eventsphere.models.TicketCategory;
import com.eventsphere.models.Venue;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

public final class VenueRepository implements Repository<Venue> {
    private static final String VENUE_COLUMNS = "SELECT id, name, location, rows, seats_per_row FROM venues";
    private final Database database;

    public VenueRepository(Database database) {
        this.database = database;
    }

    @Override
    public List<Venue> list() {
        return database.read(connection -> Jdbc.query(connection, VENUE_COLUMNS + " ORDER BY name",
                row -> mapVenue(connection, row)));
    }

    @Override
    public Optional<Venue> find(long id) {
        return database.read(connection -> find(connection, id));
    }

    public Optional<Venue> find(Connection connection, long id) throws SQLException {
        return Jdbc.one(connection, VENUE_COLUMNS + " WHERE id = ?", row -> mapVenue(connection, row), id);
    }

    public boolean nameInUse(Connection connection, String name, long excludedId) throws SQLException {
        return Jdbc.exists(connection, "SELECT 1 FROM venues WHERE name = ? AND id <> ?", name, excludedId);
    }

    public boolean hasEvents(Connection connection, long id) throws SQLException {
        return Jdbc.exists(connection, "SELECT 1 FROM events WHERE venue_id = ?", id);
    }

    public boolean hasBookedEvents(Connection connection, long id) throws SQLException {
        return Jdbc.exists(connection, """
                SELECT 1 FROM bookings b JOIN events e ON e.id = b.event_id WHERE e.venue_id = ?
                """, id);
    }

    public void clearEventInventories(Connection connection, long venueId) throws SQLException {
        Jdbc.update(connection, """
                DELETE FROM event_seats WHERE event_id IN (SELECT id FROM events WHERE venue_id = ?)
                """, venueId);
    }

    public void rebuildEventInventories(Connection connection, long venueId) throws SQLException {
        Jdbc.update(connection, """
                INSERT INTO event_seats(event_id, seat_id)
                SELECT e.id, s.id FROM events e JOIN venue_seats s ON s.venue_id = e.venue_id
                WHERE e.venue_id = ?
                """, venueId);
    }

    public long insert(Connection connection, Venue venue) throws SQLException {
        return Jdbc.insert(connection, "INSERT INTO venues(name, location, rows, seats_per_row) VALUES (?, ?, ?, ?)",
                venue.name(), venue.location(), venue.rows(), venue.seatsPerRow());
    }

    public void update(Connection connection, Venue venue) throws SQLException {
        Jdbc.update(connection, "UPDATE venues SET name = ?, location = ?, rows = ?, seats_per_row = ? WHERE id = ?",
                venue.name(), venue.location(), venue.rows(), venue.seatsPerRow(), venue.id());
    }

    public void replaceLayout(Connection connection, Venue venue, List<Seat> generatedSeats) throws SQLException {
        Jdbc.update(connection, "DELETE FROM seating_sections WHERE venue_id = ?", venue.id());
        long[] sectionIds = new long[venue.sections().size()];
        for (int index = 0; index < venue.sections().size(); index++) {
            SeatingSection section = venue.sections().get(index);
            sectionIds[index] = Jdbc.insert(connection,
                    "INSERT INTO seating_sections(venue_id, name, first_seat, last_seat) VALUES (?, ?, ?, ?)",
                    venue.id(), section.name(), section.firstSeat(), section.lastSeat());
        }

        try (var statement = connection.prepareStatement("""
                INSERT INTO venue_seats(venue_id, section_id, row_number, seat_number, label, category)
                VALUES (?, ?, ?, ?, ?, ?)
                """)) {
            for (Seat seat : generatedSeats) {
                statement.setLong(1, venue.id());
                statement.setLong(2, sectionIds[Math.toIntExact(seat.sectionId()) - 1]);
                statement.setInt(3, seat.rowNumber());
                statement.setInt(4, seat.seatNumber());
                statement.setString(5, seat.label());
                statement.setString(6, seat.category().name());
                statement.addBatch();
            }
            statement.executeBatch();
        }
    }

    public List<Seat> seats(long venueId) {
        return database.read(connection -> Jdbc.query(connection, """
                SELECT s.id, s.row_number, s.seat_number, s.label, s.section_id, x.name, s.category
                FROM venue_seats s JOIN seating_sections x ON x.id = s.section_id
                WHERE s.venue_id = ?
                ORDER BY s.row_number, s.seat_number
                """, row -> new Seat(row.getLong("id"), row.getInt("row_number"), row.getInt("seat_number"),
                row.getString("label"), row.getLong("section_id"), row.getString("name"),
                TicketCategory.valueOf(row.getString("category")), 0, SeatStatus.AVAILABLE), venueId));
    }

    public void delete(Connection connection, long id) throws SQLException {
        Jdbc.update(connection, "DELETE FROM venues WHERE id = ?", id);
    }

    private Venue mapVenue(Connection connection, ResultSet row) throws SQLException {
        long id = row.getLong("id");
        List<SeatingSection> sections = Jdbc.query(connection, """
                SELECT id, name, first_seat, last_seat FROM seating_sections
                WHERE venue_id = ? ORDER BY first_seat
                """, section -> new SeatingSection(section.getLong("id"), section.getString("name"),
                section.getInt("first_seat"), section.getInt("last_seat")), id);
        return new Venue(id, row.getString("name"), row.getString("location"),
                row.getInt("rows"), row.getInt("seats_per_row"), sections);
    }
}
