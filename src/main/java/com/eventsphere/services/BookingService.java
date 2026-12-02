package com.eventsphere.services;

import com.eventsphere.database.Database;
import com.eventsphere.exceptions.AppException;
import com.eventsphere.models.Booking;
import com.eventsphere.models.BookingStatus;
import com.eventsphere.models.Customer;
import com.eventsphere.models.Event;
import com.eventsphere.models.EventStatus;
import com.eventsphere.models.PaymentStatus;
import com.eventsphere.models.Seat;
import com.eventsphere.models.SeatStatus;
import com.eventsphere.repositories.BookingRepository;
import com.eventsphere.repositories.EventRepository;
import com.eventsphere.repositories.TicketRepository;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

public final class BookingService {
    private final Database database;
    private final BookingRepository bookings;
    private final EventRepository events;
    private final TicketRepository tickets;
    private final PricingService pricing = new PricingService();

    public BookingService(Database database) {
        this.database = database;
        bookings = new BookingRepository(database);
        events = new EventRepository(database);
        tickets = new TicketRepository(database);
    }

    public List<Booking> list() {
        return bookings.list();
    }

    public List<Seat> seats(long eventId) {
        return database.read(connection -> bookings.seats(connection, eventId));
    }

    public Booking book(long eventId, Customer input, List<Long> seatIds, PaymentStatus paymentStatus) {
        Customer customer = validate(input);
        if (seatIds == null || seatIds.isEmpty()) {
            throw new AppException("Select at least one seat.");
        }
        List<Long> requested = new ArrayList<>(seatIds);
        if (requested.contains(null) || new HashSet<>(requested).size() != requested.size()) {
            throw new AppException("Select each seat only once.");
        }
        if (paymentStatus == null) {
            throw new AppException("Choose a simulated payment status.");
        }

        return database.write(connection -> {
            Event event = events.find(connection, eventId)
                    .orElseThrow(() -> new AppException("This event no longer exists."));
            if (event.status() != EventStatus.ACTIVE) {
                throw new AppException("Only active events accept reservations.");
            }
            if (!event.endsAt().isAfter(LocalDateTime.now())) {
                throw new AppException("This event has ended and no longer accepts reservations.");
            }
            Map<Long, Seat> inventory = new HashMap<>();
            for (Seat seat : bookings.seats(connection, eventId)) {
                inventory.put(seat.id(), seat);
            }
            List<Seat> selected = new ArrayList<>();
            long total = 0;
            for (long id : requested) {
                Seat seat = inventory.get(id);
                if (seat == null || seat.status() != SeatStatus.AVAILABLE) {
                    throw new AppException("One or more seats are no longer available. Refresh the seating chart.");
                }
                selected.add(seat);
                total = pricing.add(total, pricing.price(seat.category(), event.prices()));
            }

            long customerId = bookings.addCustomer(connection, customer);
            long bookingId = bookings.addBooking(connection, reference("ES"), eventId, customerId, paymentStatus, total);
            for (Seat seat : selected) {
                bookings.allocate(connection, bookingId, eventId, seat);
                tickets.issue(connection, reference("TKT"), bookingId, seat.id());
            }
            return bookings.find(connection, bookingId).orElseThrow();
        });
    }

    public void cancel(long bookingId) {
        database.write(connection -> {
            Booking booking = bookings.find(connection, bookingId)
                    .orElseThrow(() -> new AppException("This booking no longer exists."));
            if (booking.status() == BookingStatus.CONFIRMED) {
                bookings.cancel(connection, bookingId);
            }
            return null;
        });
    }

    private static Customer validate(Customer customer) {
        if (customer == null || trim(customer.name()).isEmpty()) {
            throw new AppException("Enter the customer's name.");
        }
        String email = trim(customer.email());
        String phone = trim(customer.phone());
        if (email.isEmpty() && phone.isEmpty()) {
            throw new AppException("Enter an email address or phone number.");
        }
        if (!email.isEmpty() && !email.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")) {
            throw new AppException("Enter a valid email address.");
        }
        if (!phone.isEmpty() && !phone.matches("\\+?[0-9 ()-]+")) {
            throw new AppException("Enter a valid phone number.");
        }
        if (!phone.isEmpty() && !phone.replaceAll("\\D", "").matches("\\d{7,15}")) {
            throw new AppException("A phone number must contain between 7 and 15 digits.");
        }
        return new Customer(customer.name().trim(), email, phone);
    }

    private static String trim(String text) {
        return text == null ? "" : text.trim();
    }

    private static String reference(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().toUpperCase(Locale.ROOT);
    }
}
