package com.eventsphere;

import com.eventsphere.database.Database;
import com.eventsphere.database.DemoData;
import com.eventsphere.models.Customer;
import com.eventsphere.models.PaymentStatus;
import com.eventsphere.services.AnalyticsService;
import com.eventsphere.services.BookingService;
import com.eventsphere.services.EventService;
import com.eventsphere.services.TicketService;
import com.eventsphere.services.VenueService;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AnalyticsAndDemoTest extends ServiceTestSupport {
    @Test
    void reportsCountRevenueOnceAndExcludePendingAndCanceledBookings() {
        var event = activeEvent();
        var nextEvent = events.save(eventAt(0, venue.id(), START.plusDays(1), START.plusDays(1).plusHours(2)));
        var bookings = new BookingService(database);
        var tickets = new TicketService(database);
        var customer = new Customer("Maria Reyes", "maria@example.com", "");
        var seats = bookings.seats(event.id());
        var paid = bookings.book(event.id(), customer, List.of(seats.get(0).id(), seats.get(1).id()), PaymentStatus.PAID);
        var canceled = bookings.book(event.id(), customer, List.of(seats.get(2).id()), PaymentStatus.PAID);
        bookings.book(event.id(), customer, List.of(seats.get(3).id()), PaymentStatus.PENDING);
        bookings.book(nextEvent.id(), customer, List.of(seats.get(0).id()), PaymentStatus.PAID);
        tickets.checkIn(event.id(), tickets.list(paid.id()).getFirst().id());
        bookings.cancel(canceled.id());

        LocalDate day = paid.bookedAt().toLocalDate();
        var analytics = new AnalyticsService(database);
        var result = analytics.read(event.id(), day, day);
        assertEquals(2 * PRICES.get(seats.getFirst().category()), result.revenueCentavos());
        assertEquals(2, result.confirmedBookings());
        assertEquals(1, result.canceledBookings());
        assertEquals(2, result.soldTickets());
        assertEquals(2, result.days().getFirst().soldTickets());
        assertEquals(2, result.categorySales().get(seats.getFirst().category().name()));
        assertEquals(3, result.events().getFirst().occupiedSeats());
        assertEquals(1.0 / 3, result.attendance(), 0.0001);
        assertEquals(3.0 / event.capacity(), result.averageOccupancy(), 0.0001);
        assertEquals(0, analytics.read(event.id(), day.plusDays(1), null).revenueCentavos());
        assertEquals(0, analytics.read(0, null, day.minusDays(1)).soldTickets());
        assertThrows(IllegalArgumentException.class, () -> analytics.read(0, day, day.minusDays(1)));
    }

    @Test
    void initializationSeedsOnlyAnEmptyDatabaseAndResetPreservesOrganizerRecords() {
        var organizerEvent = activeEvent();
        var existing = new DemoData(database);
        existing.initializeOnFirstRun();
        assertEquals(1, events.list().size());
        existing.reset();
        assertEquals(6, events.list().size());

        var sampleEvent = events.list().stream().filter(event -> event.name().equals("Engineering Night 2026"))
                .findFirst().orElseThrow();
        var bookingService = new BookingService(database);
        var sampleBooking = bookingService.list().stream()
                .filter(booking -> booking.reference().startsWith("ES-DEMO-")).findFirst().orElseThrow();
        var spareSeat = bookingService.seats(sampleEvent.id()).stream()
                .filter(seat -> seat.status() == com.eventsphere.models.SeatStatus.AVAILABLE)
                .findFirst().orElseThrow();
        var reservation = bookingService.book(sampleEvent.id(), new Customer("Zoe Cruz", "zoe@example.com", ""),
                List.of(spareSeat.id()), PaymentStatus.PAID);
        var tickets = new TicketService(database);
        String ticketId = tickets.list(reservation.id()).getFirst().id();
        existing.reset();

        assertTrue(events.list().stream().anyMatch(event -> event.equals(organizerEvent)));
        assertTrue(events.list().stream().anyMatch(event -> event.id() == sampleEvent.id()));
        assertTrue(bookingService.list().stream().anyMatch(booking -> booking.reference().equals(reservation.reference())));
        assertFalse(bookingService.list().stream().anyMatch(booking -> booking.reference().equals(sampleBooking.reference())));
        assertEquals(ticketId, tickets.list(reservation.id()).getFirst().id());

        var clean = new Database(temporaryDirectory.resolve("fresh.db"));
        clean.initialize();
        var samples = new DemoData(clean);
        samples.initializeOnFirstRun();
        assertEquals(5, new EventService(clean).list().size());
        assertEquals(3, new VenueService(clean).list().size());
        var firstBookingRef = new BookingService(clean).list().getFirst().reference();
        samples.initializeOnFirstRun();
        assertEquals(firstBookingRef, new BookingService(clean).list().getFirst().reference());
        samples.reset();
        assertNotEquals(firstBookingRef, new BookingService(clean).list().getFirst().reference());
    }
}
