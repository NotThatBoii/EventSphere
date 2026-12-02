package com.eventsphere.services;

import com.eventsphere.database.Database;
import com.eventsphere.exceptions.AppException;
import com.eventsphere.models.Seat;
import com.eventsphere.models.SeatingSection;
import com.eventsphere.models.SeatStatus;
import com.eventsphere.models.TicketCategory;
import com.eventsphere.models.Venue;
import com.eventsphere.repositories.VenueRepository;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class VenueService {
    public static final int MIN_ROWS = 3;
    public static final int MAX_ROWS = 26;
    public static final int MIN_SEATS_PER_ROW = 3;
    public static final int MAX_SEATS_PER_ROW = 40;

    private final Database database;
    private final VenueRepository venues;

    public VenueService(Database database) {
        this.database = database;
        this.venues = new VenueRepository(database);
    }

    public List<Venue> list() {
        return venues.list();
    }

    public List<Seat> seats(long venueId) {
        return venues.seats(venueId);
    }

    public List<Seat> preview(Venue venue) {
        return generate(validate(venue));
    }

    public Venue save(Venue input) {
        Venue venue = validate(input);
        return database.write(connection -> {
            if (venues.nameInUse(connection, venue.name(), venue.id())) {
                throw new AppException("A venue already uses that name.");
            }
            long id = venue.id();
            if (id == 0) {
                id = venues.insert(connection, venue);
                Venue saved = new Venue(id, venue.name(), venue.location(), venue.rows(), venue.seatsPerRow(),
                        venue.sections());
                venues.replaceLayout(connection, saved, generate(saved));
            } else {
                Venue existing = venues.find(connection, id)
                        .orElseThrow(() -> new AppException("This venue no longer exists."));
                if (layoutChanged(existing, venue)) {
                    if (venues.hasBookedEvents(connection, id)) {
                        throw new AppException("This venue has booking history. Create a new venue for a different layout.");
                    }
                    venues.clearEventInventories(connection, id);
                    venues.replaceLayout(connection, venue, generate(venue));
                    venues.rebuildEventInventories(connection, id);
                }
                venues.update(connection, venue);
            }
            return venues.find(connection, id).orElseThrow();
        });
    }

    public void delete(long id) {
        database.write(connection -> {
            if (venues.find(connection, id).isEmpty()) {
                throw new AppException("This venue no longer exists.");
            }
            if (venues.hasEvents(connection, id)) {
                throw new AppException("Remove the events assigned to this venue before deleting it.");
            }
            venues.delete(connection, id);
            return null;
        });
    }

    private static Venue validate(Venue venue) {
        String name = required(venue.name(), "Enter a venue name.");
        String location = required(venue.location(), "Enter a venue location.");
        if (venue.rows() < MIN_ROWS || venue.rows() > MAX_ROWS) {
            throw new AppException("Enter between " + MIN_ROWS + " and " + MAX_ROWS + " rows.");
        }
        if (venue.seatsPerRow() < MIN_SEATS_PER_ROW || venue.seatsPerRow() > MAX_SEATS_PER_ROW) {
            throw new AppException("Enter between " + MIN_SEATS_PER_ROW + " and " + MAX_SEATS_PER_ROW + " seats per row.");
        }
        List<SeatingSection> sections = new ArrayList<>(venue.sections());
        sections.sort(Comparator.comparingInt(SeatingSection::firstSeat));
        List<SeatingSection> normalized = new ArrayList<>();
        Set<String> names = new HashSet<>();
        int nextSeat = 1;
        for (SeatingSection section : sections) {
            String sectionName = required(section.name(), "Enter a name for each seating section.");
            if (!names.add(sectionName.toLowerCase(Locale.ROOT))) {
                throw new AppException("Use a distinct name for each seating section.");
            }
            if (section.firstSeat() != nextSeat || section.lastSeat() < nextSeat
                    || section.lastSeat() > venue.seatsPerRow()) {
                throw new AppException("Seating sections must cover each seat in the row exactly once.");
            }
            normalized.add(new SeatingSection(section.id(), sectionName, section.firstSeat(), section.lastSeat()));
            nextSeat = section.lastSeat() + 1;
        }
        if (nextSeat != venue.seatsPerRow() + 1) {
            throw new AppException("Seating sections must cover each seat in the row exactly once.");
        }
        return new Venue(venue.id(), name, location, venue.rows(), venue.seatsPerRow(), normalized);
    }

    private static List<Seat> generate(Venue venue) {
        List<Seat> seats = new ArrayList<>(venue.capacity());
        int vipRows = Math.max(1, venue.rows() / 5);
        int premiumEnd = vipRows + Math.max(1, (venue.rows() * 3) / 10);
        for (int row = 1; row <= venue.rows(); row++) {
            TicketCategory category = TicketCategory.GENERAL_ADMISSION;
            if (row <= vipRows) {
                category = TicketCategory.VIP;
            } else if (row <= premiumEnd) {
                category = TicketCategory.PREMIUM;
            }
            char rowLetter = (char) ('A' + row - 1);
            for (int index = 0; index < venue.sections().size(); index++) {
                SeatingSection section = venue.sections().get(index);
                for (int column = section.firstSeat(); column <= section.lastSeat(); column++) {
                    seats.add(new Seat(0, row, column, rowLetter + String.valueOf(column), index + 1L,
                            section.name(), category, 0, SeatStatus.AVAILABLE));
                }
            }
        }
        return List.copyOf(seats);
    }

    private static boolean layoutChanged(Venue before, Venue after) {
        if (before.rows() != after.rows() || before.seatsPerRow() != after.seatsPerRow()
                || before.sections().size() != after.sections().size()) {
            return true;
        }
        for (int index = 0; index < before.sections().size(); index++) {
            SeatingSection first = before.sections().get(index);
            SeatingSection second = after.sections().get(index);
            if (!first.name().equals(second.name()) || first.firstSeat() != second.firstSeat()
                    || first.lastSeat() != second.lastSeat()) {
                return true;
            }
        }
        return false;
    }

    private static String required(String text, String message) {
        if (text == null || text.isBlank()) {
            throw new AppException(message);
        }
        return text.trim();
    }
}
