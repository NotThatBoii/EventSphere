package com.eventsphere;

import com.eventsphere.database.Database;
import com.eventsphere.exceptions.AppException;
import com.eventsphere.models.Customer;
import com.eventsphere.models.Event;
import com.eventsphere.models.EventStatus;
import com.eventsphere.models.PaymentStatus;
import com.eventsphere.models.Seat;
import com.eventsphere.models.SeatingSection;
import com.eventsphere.models.TicketCategory;
import com.eventsphere.models.Venue;
import com.eventsphere.services.BookingService;
import com.eventsphere.services.EventService;
import com.eventsphere.services.VenueService;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class EventVenueServiceTest extends ServiceTestSupport {
    @Test
    void createsEventsWithVenueCapacityAndConfiguredPrices() {
        Event result = activeEvent();

        assertTrue(result.id() > 0);
        assertEquals(48, result.capacity());
        assertEquals(venue.name(), result.venueName());
        assertEquals(PRICES, result.prices());
        assertEquals(result, events.list().getFirst());
    }

    @Test
    void rejectsInvalidDetailsAndIncompletePricing() {
        assertThrows(AppException.class, () -> events.save(eventAt(0, venue.id(), START, START)));
        assertThrows(AppException.class, () -> events.save(eventAt(0, venue.id() + 100, START, START.plusHours(1))));
        Event missingPrices = new Event(0, "Engineering Forum", "", "Conference", venue.id(), "", START,
                START.plusHours(1), EventStatus.ACTIVE, Map.of(TicketCategory.VIP, 500L), 0);
        Event blankName = new Event(0, " ", "", "Conference", venue.id(), "", START, START.plusHours(1),
                EventStatus.ACTIVE, PRICES, 0);
        assertThrows(AppException.class, () -> events.save(missingPrices));
        assertThrows(AppException.class, () -> events.save(blankName));
        assertEquals(0, count("events"));
    }

    @Test
    void rejectsOverlappingScheduleAllowsTouchingEndpointsAndReleasesCancelledSlot() {
        Event first = activeEvent();
        assertThrows(AppException.class,
                () -> events.save(eventAt(0, venue.id(), START.minusHours(1), START.plusMinutes(5))));
        assertThrows(AppException.class,
                () -> events.save(eventAt(0, venue.id(), START.plusMinutes(30), START.plusMinutes(60))));

        Event next = events.save(eventAt(0, venue.id(), first.endsAt(), first.endsAt().plusHours(1)));
        assertThrows(AppException.class,
                () -> events.save(eventAt(next.id(), venue.id(), START.plusMinutes(60), next.endsAt())));
        events.cancel(first.id());
        assertEquals(EventStatus.CANCELLED, events.find(first.id()).orElseThrow().status());
        assertDoesNotThrow(this::activeEvent);
    }

    @Test
    void generatesUniqueLabelsAndSectionBoundaries() {
        List<Seat> seats = venues.seats(venue.id());
        assertEquals(48, seats.size());
        assertEquals(48, seats.stream().map(Seat::label).distinct().count());
        assertEquals("A1", seats.getFirst().label());
        assertEquals("F8", seats.getLast().label());
        assertEquals("Left", seats.get(3).sectionName());
        assertEquals("Right", seats.get(4).sectionName());
        assertEquals(List.of(TicketCategory.VIP, TicketCategory.PREMIUM, TicketCategory.GENERAL_ADMISSION),
                seats.stream().map(Seat::category).distinct().toList());
        assertThrows(AppException.class, () -> venues.save(new Venue(0, "Bad", "Cebu", 3, 6,
                List.of(new SeatingSection(0, "Left", 1, 3), new SeatingSection(0, "Right", 5, 6)))));
    }

    @Test
    void updatesUnbookedInventoryThenProtectsBookedLayoutAndEventHistory() {
        Event event = activeEvent();
        Venue bigger = venues.save(new Venue(venue.id(), venue.name(), venue.location(), 7, 8, venue.sections()));
        assertEquals(56, events.find(event.id()).orElseThrow().capacity());

        BookingService bookings = new BookingService(database);
        bookings.book(event.id(), new Customer("Jessa Reyes", "jessa@example.com", ""),
                List.of(bookings.seats(event.id()).getFirst().id()), PaymentStatus.PAID);
        assertThrows(AppException.class, () -> venues.save(venue));
        assertThrows(AppException.class, () -> events.delete(event.id()));
        Venue alternate = venues.save(new Venue(0, "Cebu Theater", "Cebu City", 6, 8, venue.sections()));
        assertThrows(AppException.class,
                () -> events.save(eventAt(event.id(), alternate.id(), event.startsAt(), event.endsAt())));

        Venue renamed = venues.save(new Venue(bigger.id(), "Engineering Auditorium", bigger.location(),
                bigger.rows(), bigger.seatsPerRow(), bigger.sections()));
        assertEquals(renamed.name(), events.find(event.id()).orElseThrow().venueName());
    }

    @Test
    void replacingEmptyLayoutDoesNotReuseStaleSeatIds() {
        Event event = activeEvent();
        BookingService bookings = new BookingService(database);
        long staleId = bookings.seats(event.id()).getFirst().id();
        venues.save(new Venue(venue.id(), venue.name(), venue.location(), 7, 8, venue.sections()));
        assertTrue(bookings.seats(event.id()).stream().noneMatch(seat -> seat.id() == staleId));
        Customer customer = new Customer("Jessa Reyes", "jessa@example.com", "");
        assertThrows(AppException.class, () -> bookings.book(event.id(), customer, List.of(staleId), PaymentStatus.PAID));
    }

    @Test
    void reopensExistingDataAndEnablesForeignKeysOnEachConnection() throws Exception {
        Event event = activeEvent();
        Database reopened = new Database(database.path());
        reopened.initialize();
        assertEquals(List.of(event), new EventService(reopened).list());
        assertEquals(48, new VenueService(reopened).seats(venue.id()).size());
        try (var connection = reopened.open(); var statement = connection.createStatement();
             var row = statement.executeQuery("PRAGMA foreign_keys")) {
            assertTrue(row.next());
            assertEquals(1, row.getInt(1));
        }
    }
}
