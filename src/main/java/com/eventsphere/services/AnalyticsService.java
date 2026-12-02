package com.eventsphere.services;

import com.eventsphere.database.Database;

import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class AnalyticsService {
    public record EventPerformance(long id, String name, String status, int capacity, long confirmedBookings,
                                   long canceledBookings, long soldTickets, long occupiedSeats, long checkedIn,
                                   long revenueCentavos) {
        public double occupancy() { return capacity == 0 ? 0 : (double) occupiedSeats / capacity; }
        public double attendance() { return occupiedSeats == 0 ? 0 : (double) checkedIn / occupiedSeats; }
    }

    public record Day(LocalDate date, long bookings, long soldTickets) {}

    public record Snapshot(List<EventPerformance> events, List<Day> days, Map<String, Long> categorySales) {
        public long confirmedBookings() { return events.stream().mapToLong(EventPerformance::confirmedBookings).sum(); }
        public long canceledBookings() { return events.stream().mapToLong(EventPerformance::canceledBookings).sum(); }
        public long soldTickets() { return events.stream().mapToLong(EventPerformance::soldTickets).sum(); }
        public long revenueCentavos() { return events.stream().mapToLong(EventPerformance::revenueCentavos).sum(); }
        public double averageOccupancy() {
            return events.stream().filter(event -> !event.status().equals("CANCELLED"))
                    .mapToDouble(EventPerformance::occupancy).average().orElse(0);
        }
        public double attendance() {
            long reserved = events.stream().mapToLong(EventPerformance::occupiedSeats).sum();
            return reserved == 0 ? 0 : (double) events.stream().mapToLong(EventPerformance::checkedIn).sum() / reserved;
        }
    }

    private static final String BOOKING_SCOPE = """
            WHERE (? = 0 OR b.event_id = ?)
              AND (? IS NULL OR b.booked_at >= ?)
              AND (? IS NULL OR b.booked_at < ?)
            """;
    private final Database database;

    public AnalyticsService(Database database) {
        this.database = database;
    }

    public Snapshot read(long eventId, LocalDate from, LocalDate through) {
        if (from != null && through != null && through.isBefore(from)) {
            throw new IllegalArgumentException("The end date must be on or after the start date.");
        }
        String performanceSql = """
                WITH scoped AS (SELECT b.* FROM bookings b
                """ + BOOKING_SCOPE + """
                ), booking_stats AS (
                    SELECT event_id,
                        SUM(CASE WHEN status = 'CONFIRMED' THEN 1 ELSE 0 END) AS confirmed_count,
                        SUM(CASE WHEN status = 'CANCELLED' THEN 1 ELSE 0 END) AS canceled_count,
                        SUM(CASE WHEN status = 'CONFIRMED' AND payment_status = 'PAID'
                            THEN total_centavos ELSE 0 END) AS revenue
                    FROM scoped GROUP BY event_id
                ), seat_stats AS (
                    SELECT b.event_id,
                        SUM(CASE WHEN b.status = 'CONFIRMED' AND b.payment_status = 'PAID'
                            AND bs.released = 0 THEN 1 ELSE 0 END) AS sold,
                        SUM(CASE WHEN bs.released = 0 THEN 1 ELSE 0 END) AS occupied,
                        SUM(CASE WHEN ci.ticket_id IS NOT NULL THEN 1 ELSE 0 END) AS checked_in
                    FROM scoped b
                    JOIN booking_seats bs ON bs.booking_id = b.id
                    LEFT JOIN tickets t ON t.booking_id = bs.booking_id AND t.seat_id = bs.seat_id
                    LEFT JOIN check_ins ci ON ci.ticket_id = t.id
                    GROUP BY b.event_id
                )
                SELECT e.id, e.name, e.status,
                       (SELECT COUNT(*) FROM event_seats es WHERE es.event_id = e.id) AS capacity,
                       COALESCE(b.confirmed_count, 0), COALESCE(b.canceled_count, 0),
                       COALESCE(s.sold, 0), COALESCE(s.occupied, 0), COALESCE(s.checked_in, 0),
                       COALESCE(b.revenue, 0)
                FROM events e
                LEFT JOIN booking_stats b ON b.event_id = e.id
                LEFT JOIN seat_stats s ON s.event_id = e.id
                WHERE (? = 0 OR e.id = ?)
                ORDER BY e.starts_at, e.id
                """;
        String trendSql = """
                SELECT substr(b.booked_at, 1, 10) AS day,
                       SUM(CASE WHEN b.status = 'CONFIRMED' THEN 1 ELSE 0 END),
                       SUM(CASE WHEN b.status = 'CONFIRMED' AND b.payment_status = 'PAID'
                           THEN (SELECT COUNT(*) FROM booking_seats bs
                                 WHERE bs.booking_id = b.id AND bs.released = 0) ELSE 0 END)
                FROM bookings b
                """ + BOOKING_SCOPE + " GROUP BY day ORDER BY day";
        String categorySql = """
                SELECT vs.category, COUNT(*)
                FROM bookings b
                JOIN booking_seats bs ON bs.booking_id = b.id
                JOIN venue_seats vs ON vs.id = bs.seat_id
                """ + BOOKING_SCOPE + """
                AND b.status = 'CONFIRMED' AND b.payment_status = 'PAID' AND bs.released = 0
                GROUP BY vs.category ORDER BY vs.category
                """;
        try (var connection = database.open();
             var performance = connection.prepareStatement(performanceSql);
             var trend = connection.prepareStatement(trendSql);
             var category = connection.prepareStatement(categorySql)) {
            connection.setAutoCommit(false);
            bindFilters(performance, eventId, from, through);
            performance.setLong(7, eventId);
            performance.setLong(8, eventId);
            bindFilters(trend, eventId, from, through);
            bindFilters(category, eventId, from, through);

            List<EventPerformance> events = new ArrayList<>();
            try (var rows = performance.executeQuery()) {
                while (rows.next()) {
                    events.add(new EventPerformance(rows.getLong(1), rows.getString(2), rows.getString(3),
                            rows.getInt(4), rows.getLong(5), rows.getLong(6), rows.getLong(7),
                            rows.getLong(8), rows.getLong(9), rows.getLong(10)));
                }
            }
            List<Day> days = new ArrayList<>();
            try (var rows = trend.executeQuery()) {
                while (rows.next()) {
                    days.add(new Day(LocalDate.parse(rows.getString(1)), rows.getLong(2), rows.getLong(3)));
                }
            }
            Map<String, Long> categorySales = new LinkedHashMap<>();
            try (var rows = category.executeQuery()) {
                while (rows.next()) {
                    categorySales.put(rows.getString(1), rows.getLong(2));
                }
            }
            connection.commit();
            return new Snapshot(List.copyOf(events), List.copyOf(days), Map.copyOf(categorySales));
        } catch (SQLException exception) {
            throw new IllegalStateException("Could not calculate analytics from the local database.", exception);
        }
    }

    private static void bindFilters(PreparedStatement statement, long eventId, LocalDate from, LocalDate through)
            throws SQLException {
        String start = from == null ? null : LocalDateTime.of(from, java.time.LocalTime.MIDNIGHT).toString();
        String end = through == null ? null : through.plusDays(1).atStartOfDay().toString();
        statement.setLong(1, eventId);
        statement.setLong(2, eventId);
        statement.setString(3, start);
        statement.setString(4, start);
        statement.setString(5, end);
        statement.setString(6, end);
    }
}
