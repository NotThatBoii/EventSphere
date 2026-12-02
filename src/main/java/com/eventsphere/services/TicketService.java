package com.eventsphere.services;

import com.eventsphere.database.Database;
import com.eventsphere.models.CheckInResult;
import com.eventsphere.models.CheckInResult.Status;
import com.eventsphere.models.Ticket;
import com.eventsphere.repositories.TicketRepository;
import com.eventsphere.repositories.TicketRepository.TicketValidation;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Locale;

public final class TicketService {
    private final Database database;
    private final TicketRepository tickets;

    public TicketService(Database database) {
        this.database = database;
        tickets = new TicketRepository(database);
    }

    public List<Ticket> list(long bookingId) {
        return tickets.list(bookingId);
    }

    public CheckInResult validate(long eventId, String ticketId) {
        return database.read(connection -> validate(connection, eventId, normalize(ticketId)));
    }

    public CheckInResult checkIn(long eventId, String ticketId) {
        String id = normalize(ticketId);
        return database.write(connection -> {
            CheckInResult result = validate(connection, eventId, id);
            if (result.status() != Status.VALID) {
                return result;
            }
            tickets.checkIn(connection, id);
            return new CheckInResult(Status.CHECKED_IN, "Ticket accepted. Attendee checked in.");
        });
    }

    private CheckInResult validate(Connection connection, long eventId, String id) throws SQLException {
        if (id.isEmpty()) {
            return new CheckInResult(Status.INVALID, "Enter a ticket ID.");
        }
        TicketValidation ticket = tickets.findValidation(connection, id).orElse(null);
        if (ticket == null) {
            return new CheckInResult(Status.INVALID, "No ticket matches this ID.");
        }
        if (eventId != 0 && eventId != ticket.eventId()) {
            return new CheckInResult(Status.EVENT_MISMATCH, "This ticket belongs to a different event.");
        }
        return switch (ticket.status()) {
            case CANCELLED -> new CheckInResult(Status.CANCELLED, "This ticket was cancelled.");
            case CHECKED_IN -> new CheckInResult(Status.ALREADY_USED, "This ticket has already been checked in.");
            case VALID -> new CheckInResult(Status.VALID, "Ticket is valid and ready for check-in.");
        };
    }

    private static String normalize(String ticketId) {
        return ticketId == null ? "" : ticketId.strip().toUpperCase(Locale.ROOT);
    }
}
