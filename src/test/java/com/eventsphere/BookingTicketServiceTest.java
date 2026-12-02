package com.eventsphere;

import com.eventsphere.database.Database;
import com.eventsphere.exceptions.AppException;
import com.eventsphere.models.Booking;
import com.eventsphere.models.BookingStatus;
import com.eventsphere.models.CheckInResult.Status;
import com.eventsphere.models.Customer;
import com.eventsphere.models.Event;
import com.eventsphere.models.EventStatus;
import com.eventsphere.models.GeneralAdmissionTicket;
import com.eventsphere.models.PaymentStatus;
import com.eventsphere.models.PremiumTicket;
import com.eventsphere.models.Seat;
import com.eventsphere.models.SeatStatus;
import com.eventsphere.models.Ticket;
import com.eventsphere.models.TicketCategory;
import com.eventsphere.models.TicketStatus;
import com.eventsphere.models.VIPTicket;
import com.eventsphere.services.BookingService;
import com.eventsphere.services.TicketService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class BookingTicketServiceTest extends ServiceTestSupport {
    private static final Customer CUSTOMER = new Customer("Lina Cruz", "lina@example.com", "+63 917 555 0142");
    private BookingService bookings;
    private TicketService tickets;
    private Event event;

    @BeforeEach
    void openServices() {
        bookings = new BookingService(database);
        tickets = new TicketService(database);
        event = activeEvent();
    }

    @Test
    void issuesPerSeatTicketsAtTheirConfiguredPrices() {
        List<Seat> inventory = bookings.seats(event.id());
        Booking booking = bookings.book(event.id(), CUSTOMER,
                List.of(inventory.getFirst().id(), inventory.get(8).id(), inventory.getLast().id()), PaymentStatus.PAID);
        List<Ticket> issued = tickets.list(booking.id());

        assertEquals(206_850, booking.totalCentavos());
        assertEquals(3, issued.stream().map(Ticket::id).distinct().count());
        assertInstanceOf(VIPTicket.class, issued.getFirst());
        assertInstanceOf(PremiumTicket.class, issued.get(1));
        assertInstanceOf(GeneralAdmissionTicket.class, issued.getLast());
        for (Ticket ticket : issued) {
            assertEquals(PRICES.get(ticket.category()).longValue(), ticket.priceCentavos());
            assertEquals(TicketStatus.VALID, ticket.status());
            assertEquals(CUSTOMER.name(), ticket.customerName());
        }
        assertEquals(TicketCategory.VIP, issued.getFirst().category());
        assertEquals(3, booking.seatCount());
        assertEquals(CUSTOMER.phone(), booking.phone());
    }

    @Test
    void tracksAvailabilityPerEventInSameVenue() {
        Event later = events.save(eventAt(0, venue.id(), START.plusDays(1), START.plusDays(1).plusHours(2)));
        long seatId = bookings.seats(event.id()).getFirst().id();
        Booking earlierBooking = book(seatId);
        Booking laterBooking = bookings.book(later.id(), CUSTOMER, List.of(seatId), PaymentStatus.PENDING);

        assertNotEquals(earlierBooking.reference(), laterBooking.reference());
        assertNotEquals(tickets.list(earlierBooking.id()).getFirst().id(), tickets.list(laterBooking.id()).getFirst().id());
        assertEquals(SeatStatus.RESERVED, seatStatus(earlierBooking.eventId(), seatId));
        assertEquals(SeatStatus.RESERVED, seatStatus(laterBooking.eventId(), seatId));
    }

    @Test
    void rejectsCompetingReservationsAndLeavesOnlyOneBooking() throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        long seatId = bookings.seats(event.id()).getFirst().id();
        Callable<Boolean> reserve = () -> {
            if (!start.await(3, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Concurrent test did not start");
            }
            try {
                book(seatId);
                return true;
            } catch (AppException e) {
                assertTrue(e.getMessage().contains("no longer available"), e::getMessage);
                return false;
            }
        };

        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(reserve);
            var second = executor.submit(reserve);
            start.countDown();
            assertNotEquals(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS));
        }
        assertEquals(1, count("customers"));
        assertEquals(1, count("bookings"));
        assertEquals(1, count("booking_seats"));
        assertEquals(1, count("tickets"));
    }

    @Test
    void databaseIndependentlyRejectsDuplicateSeatAllocation() {
        long seatId = bookings.seats(event.id()).getFirst().id();
        Booking existing = book(seatId);

        assertThrows(AppException.class, () -> database.write(connection -> {
            try (var statement = connection.prepareStatement("""
                    INSERT INTO bookings(id, reference, event_id, customer_id, booked_at, status, payment_status,
                                         total_centavos)
                    SELECT id + 1000, reference || '-COPY', event_id, customer_id, booked_at, status, payment_status,
                           total_centavos
                    FROM bookings WHERE id = ?
                    """)) {
                statement.setLong(1, existing.id());
                statement.executeUpdate();
            }
            try (var statement = connection.prepareStatement("""
                    INSERT INTO booking_seats(booking_id, event_id, seat_id, price_centavos)
                    SELECT booking_id + 1000, event_id, seat_id, price_centavos
                    FROM booking_seats WHERE booking_id = ?
                    """)) {
                statement.setLong(1, existing.id());
                statement.executeUpdate();
            }
            return null;
        }));
        assertEquals(1, count("bookings"));
        assertEquals(1, count("booking_seats"));
    }

    @Test
    void rollsBackCustomerBookingAllocationAndFirstTicketIfSecondTicketFails() {
        List<Long> ids = bookings.seats(event.id()).stream().limit(2).map(Seat::id).toList();
        database.write(connection -> {
            try (var statement = connection.createStatement()) {
                statement.execute("""
                        CREATE TRIGGER reject_second_ticket BEFORE INSERT ON tickets
                        WHEN EXISTS (SELECT 1 FROM tickets WHERE booking_id = NEW.booking_id)
                        BEGIN SELECT RAISE(ABORT, 'Simulated ticket write failure'); END
                        """);
            }
            return null;
        });

        AppException failure = assertThrows(AppException.class,
                () -> bookings.book(event.id(), CUSTOMER, ids, PaymentStatus.PAID));
        assertTrue(failure.getCause().getMessage().contains("Simulated ticket write failure"));
        for (String table : List.of("customers", "bookings", "booking_seats", "tickets")) {
            assertEquals(0, count(table), table);
        }
        assertTrue(ids.stream().allMatch(id -> seatStatus(event.id(), id) == SeatStatus.AVAILABLE));
    }

    @Test
    void validatesAndChecksInOnlyOnce() {
        long differentEvent = events.save(eventAt(0, venue.id(), START.plusDays(1), START.plusDays(1).plusHours(2))).id();
        long seatId = bookings.seats(event.id()).getFirst().id();
        Ticket ticket = tickets.list(book(seatId).id()).getFirst();

        assertEquals(Status.INVALID, tickets.validate(event.id(), "missing").status());
        assertEquals(Status.EVENT_MISMATCH, tickets.checkIn(differentEvent, ticket.id()).status());
        assertEquals(Status.VALID, tickets.validate(event.id(), ticket.id().toLowerCase(Locale.ROOT)).status());
        assertEquals(0, count("check_ins"));
        assertEquals(Status.CHECKED_IN, tickets.checkIn(event.id(), ticket.id()).status());
        assertEquals(Status.ALREADY_USED, tickets.checkIn(event.id(), ticket.id()).status());
        assertEquals(1, count("check_ins"));
        assertEquals(SeatStatus.CHECKED_IN, seatStatus(event.id(), seatId));
    }

    @Test
    void cancellationRetainsCheckInHistoryAndReopensUnusedSeats() {
        List<Long> ids = bookings.seats(event.id()).stream().limit(2).map(Seat::id).toList();
        Booking booking = bookings.book(event.id(), CUSTOMER, ids, PaymentStatus.PAID);
        List<Ticket> issued = tickets.list(booking.id());
        tickets.checkIn(event.id(), issued.getFirst().id());

        bookings.cancel(booking.id());
        assertEquals(BookingStatus.CANCELLED, bookings.list().getFirst().status());
        assertEquals(SeatStatus.CHECKED_IN, seatStatus(event.id(), ids.getFirst()));
        assertEquals(SeatStatus.AVAILABLE, seatStatus(event.id(), ids.getLast()));
        assertEquals(Status.ALREADY_USED, tickets.validate(event.id(), issued.getFirst().id()).status());
        assertEquals(Status.CANCELLED, tickets.validate(event.id(), issued.getLast().id()).status());
        assertEquals(1, count("check_ins"));
        assertDoesNotThrow(() -> book(ids.getLast()));
    }

    @Test
    void eventCancellationInvalidatesUnusedTicketsAndDisablesNewBookings() {
        long seatId = bookings.seats(event.id()).getFirst().id();
        Booking booking = book(seatId);
        String ticketId = tickets.list(booking.id()).getFirst().id();

        events.cancel(event.id());

        assertEquals(Status.CANCELLED, tickets.validate(event.id(), ticketId).status());
        assertEquals(SeatStatus.AVAILABLE, seatStatus(event.id(), seatId));
        assertEquals(BookingStatus.CANCELLED, bookings.list().getFirst().status());
        assertThrows(AppException.class, () -> book(seatId));
    }

    @Test
    void endedActiveEventsAndDraftsRejectNewBookings() {
        LocalDateTime yesterday = LocalDateTime.now().minusDays(1);
        Event endedActive = events.save(eventAt(0, venue.id(), yesterday, yesterday.plusHours(1)));
        long oldSeat = bookings.seats(endedActive.id()).getFirst().id();
        assertThrows(AppException.class,
                () -> bookings.book(endedActive.id(), CUSTOMER, List.of(oldSeat), PaymentStatus.PAID));

        Event draft = events.save(new Event(0, "Draft", "", "Academic", venue.id(), venue.name(),
                START.plusDays(1), START.plusDays(1).plusHours(2), EventStatus.DRAFT, PRICES, 0));
        long draftSeat = bookings.seats(draft.id()).getFirst().id();
        assertThrows(AppException.class,
                () -> bookings.book(draft.id(), CUSTOMER, List.of(draftSeat), PaymentStatus.PAID));
        assertEquals(0, count("bookings"));
    }

    @Test
    void bookingAndCheckInPersistAfterReopeningDatabase() {
        long seatId = bookings.seats(event.id()).getFirst().id();
        Booking original = book(seatId);
        Ticket ticket = tickets.list(original.id()).getFirst();
        assertEquals(Status.CHECKED_IN, tickets.checkIn(event.id(), ticket.id()).status());

        Database reopened = new Database(database.path());
        reopened.initialize();
        BookingService restoredBookings = new BookingService(reopened);
        TicketService restoredTickets = new TicketService(reopened);
        assertEquals(original, restoredBookings.list().getFirst());
        assertEquals(TicketStatus.CHECKED_IN, restoredTickets.list(original.id()).getFirst().status());
        assertEquals(Status.ALREADY_USED, restoredTickets.checkIn(event.id(), ticket.id()).status());
    }

    private Booking book(long seatId) {
        return bookings.book(event.id(), CUSTOMER, List.of(seatId), PaymentStatus.PAID);
    }

    private SeatStatus seatStatus(long eventId, long seatId) {
        return bookings.seats(eventId).stream().filter(seat -> seat.id() == seatId).findFirst().orElseThrow().status();
    }
}
