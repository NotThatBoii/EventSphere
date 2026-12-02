package com.eventsphere.repositories;

import com.eventsphere.database.Database;
import com.eventsphere.interfaces.Repository;
import com.eventsphere.models.Booking;
import com.eventsphere.models.BookingStatus;
import com.eventsphere.models.Customer;
import com.eventsphere.models.PaymentStatus;
import com.eventsphere.models.Seat;
import com.eventsphere.models.SeatStatus;
import com.eventsphere.models.TicketCategory;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public final class BookingRepository implements Repository<Booking> {
    private static final String BOOKING_COLUMNS = """
            SELECT b.*, e.name AS event_name, c.name AS customer_name, c.email, c.phone,
                   (SELECT COUNT(*) FROM booking_seats bs WHERE bs.booking_id = b.id) AS seat_count
            FROM bookings b JOIN events e ON e.id = b.event_id JOIN customers c ON c.id = b.customer_id
            """;
    private final Database database;

    public BookingRepository(Database database) {
        this.database = database;
    }

    @Override
    public List<Booking> list() {
        return database.read(connection -> Jdbc.query(connection, BOOKING_COLUMNS + " ORDER BY b.booked_at DESC, b.id DESC",
                BookingRepository::mapBooking));
    }

    @Override
    public Optional<Booking> find(long id) {
        return database.read(connection -> find(connection, id));
    }

    public Optional<Booking> find(Connection connection, long id) throws SQLException {
        return Jdbc.one(connection, BOOKING_COLUMNS + " WHERE b.id = ?", BookingRepository::mapBooking, id);
    }

    public List<Seat> seats(Connection connection, long eventId) throws SQLException {
        return Jdbc.query(connection, """
                SELECT s.id, s.row_number, s.seat_number, s.label, p.price_centavos,
                       s.category, s.section_id, section.name AS section_name,
                       CASE WHEN t.status = 'CHECKED_IN' THEN 'CHECKED_IN'
                            WHEN bs.booking_id IS NULL THEN 'AVAILABLE'
                            ELSE 'RESERVED' END AS seat_status
                FROM event_seats es
                JOIN venue_seats s ON s.id = es.seat_id
                JOIN seating_sections section ON section.id = s.section_id
                JOIN event_prices p ON p.event_id = es.event_id AND p.category = s.category
                LEFT JOIN booking_seats bs ON bs.event_id = es.event_id AND bs.seat_id = es.seat_id AND bs.released = 0
                LEFT JOIN tickets t ON t.booking_id = bs.booking_id AND t.seat_id = bs.seat_id
                WHERE es.event_id = ?
                ORDER BY s.row_number, s.seat_number
                """, row -> new Seat(row.getLong("id"), row.getInt("row_number"), row.getInt("seat_number"),
                row.getString("label"), row.getLong("section_id"), row.getString("section_name"),
                TicketCategory.valueOf(row.getString("category")), row.getLong("price_centavos"),
                SeatStatus.valueOf(row.getString("seat_status"))), eventId);
    }

    public long addCustomer(Connection connection, Customer customer) throws SQLException {
        return Jdbc.insert(connection, "INSERT INTO customers(name, email, phone) VALUES (?, ?, ?)",
                customer.name(), customer.email(), customer.phone());
    }

    public long addBooking(Connection connection, String reference, long eventId, long customerId,
                           PaymentStatus paymentStatus, long total) throws SQLException {
        return Jdbc.insert(connection, """
                INSERT INTO bookings(reference, event_id, customer_id, booked_at, status, payment_status, total_centavos)
                VALUES (?, ?, ?, ?, 'CONFIRMED', ?, ?)
                """, reference, eventId, customerId, Database.timestamp(LocalDateTime.now()),
                paymentStatus.name(), total);
    }

    public void allocate(Connection connection, long bookingId, long eventId, Seat seat) throws SQLException {
        Jdbc.update(connection, """
                INSERT INTO booking_seats(booking_id, event_id, seat_id, price_centavos) VALUES (?, ?, ?, ?)
                """, bookingId, eventId, seat.id(), seat.priceCentavos());
    }

    public void cancel(Connection connection, long id) throws SQLException {
        Jdbc.update(connection, """
                UPDATE booking_seats SET released = 1
                WHERE booking_id = ? AND NOT EXISTS (
                    SELECT 1 FROM tickets t WHERE t.booking_id = booking_seats.booking_id
                      AND t.seat_id = booking_seats.seat_id AND t.status = 'CHECKED_IN'
                )
                """, id);
        Jdbc.update(connection, "UPDATE tickets SET status = 'CANCELLED' WHERE booking_id = ? AND status = 'VALID'", id);
        Jdbc.update(connection, "UPDATE bookings SET status = 'CANCELLED' WHERE id = ?", id);
    }

    public void cancelForEvent(Connection connection, long eventId) throws SQLException {
        List<Long> ids = Jdbc.query(connection, """
                SELECT id FROM bookings WHERE event_id = ? AND status = 'CONFIRMED'
                """, row -> row.getLong("id"), eventId);
        for (long id : ids) {
            cancel(connection, id);
        }
    }

    private static Booking mapBooking(ResultSet row) throws SQLException {
        return new Booking(row.getLong("id"), row.getString("reference"), row.getLong("event_id"),
                row.getString("event_name"), row.getString("customer_name"), row.getString("email"),
                row.getString("phone"), LocalDateTime.parse(row.getString("booked_at")),
                BookingStatus.valueOf(row.getString("status")), PaymentStatus.valueOf(row.getString("payment_status")),
                row.getLong("total_centavos"), row.getInt("seat_count"));
    }
}
