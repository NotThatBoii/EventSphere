package com.eventsphere.repositories;

import com.eventsphere.database.Database;
import com.eventsphere.models.GeneralAdmissionTicket;
import com.eventsphere.models.PremiumTicket;
import com.eventsphere.models.Ticket;
import com.eventsphere.models.TicketCategory;
import com.eventsphere.models.TicketStatus;
import com.eventsphere.models.VIPTicket;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public final class TicketRepository {
    private final Database database;

    public TicketRepository(Database database) {
        this.database = database;
    }

    public List<Ticket> list(long bookingId) {
        return database.read(connection -> Jdbc.query(connection, """
                SELECT t.id, t.status, e.name AS event_name, e.starts_at, v.name AS venue_name, c.name AS customer_name,
                       s.label, s.category, bs.price_centavos
                FROM tickets t
                JOIN booking_seats bs ON bs.booking_id = t.booking_id AND bs.seat_id = t.seat_id
                JOIN bookings b ON b.id = t.booking_id
                JOIN customers c ON c.id = b.customer_id
                JOIN events e ON e.id = b.event_id
                JOIN venues v ON v.id = e.venue_id
                JOIN venue_seats s ON s.id = bs.seat_id
                WHERE t.booking_id = ?
                ORDER BY s.row_number, s.seat_number
                """, TicketRepository::mapTicket, bookingId));
    }

    public void issue(Connection connection, String id, long bookingId, long seatId) throws SQLException {
        Jdbc.update(connection, "INSERT INTO tickets(id, booking_id, seat_id, status) VALUES (?, ?, ?, 'VALID')",
                id, bookingId, seatId);
    }

    public Optional<TicketValidation> findValidation(Connection connection, String ticketId) throws SQLException {
        return Jdbc.one(connection, """
                SELECT b.event_id, t.status FROM tickets t JOIN bookings b ON b.id = t.booking_id WHERE t.id = ?
                """, row -> new TicketValidation(row.getLong("event_id"),
                TicketStatus.valueOf(row.getString("status"))), ticketId);
    }

    public void checkIn(Connection connection, String ticketId) throws SQLException {
        Jdbc.update(connection, "INSERT INTO check_ins(ticket_id, checked_in_at) VALUES (?, ?)",
                ticketId, Database.timestamp(LocalDateTime.now()));
        Jdbc.update(connection, "UPDATE tickets SET status = 'CHECKED_IN' WHERE id = ?", ticketId);
    }

    private static Ticket mapTicket(ResultSet row) throws SQLException {
        Ticket.Details details = new Ticket.Details(row.getString("id"), row.getString("event_name"),
                LocalDateTime.parse(row.getString("starts_at")), row.getString("venue_name"),
                row.getString("customer_name"), row.getString("label"), row.getLong("price_centavos"),
                TicketStatus.valueOf(row.getString("status")));
        return switch (TicketCategory.valueOf(row.getString("category"))) {
            case VIP -> new VIPTicket(details);
            case PREMIUM -> new PremiumTicket(details);
            case GENERAL_ADMISSION -> new GeneralAdmissionTicket(details);
        };
    }

    public record TicketValidation(long eventId, TicketStatus status) { }
}
