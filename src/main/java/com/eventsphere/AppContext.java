package com.eventsphere;

import com.eventsphere.controllers.ShellController;
import com.eventsphere.database.Database;
import com.eventsphere.database.DemoData;
import com.eventsphere.services.AnalyticsService;
import com.eventsphere.services.BookingService;
import com.eventsphere.services.EventService;
import com.eventsphere.services.SeatRecommendationService;
import com.eventsphere.services.TicketService;
import com.eventsphere.services.VenueService;

import java.sql.SQLException;

public final class AppContext {
    private final Database database;
    private final DemoData demoData;
    private final AnalyticsService analyticsService;
    private final EventService eventService;
    private final VenueService venueService;
    private final BookingService bookingService;
    private final TicketService ticketService;
    private final SeatRecommendationService recommendationService;
    private ShellController shell;
    private long selectedEventId;

    public AppContext(Database database) {
        this.database = database;
        demoData = new DemoData(database);
        analyticsService = new AnalyticsService(database);
        eventService = new EventService(database);
        venueService = new VenueService(database);
        bookingService = new BookingService(database);
        ticketService = new TicketService(database);
        recommendationService = new SeatRecommendationService();
    }

    void attach(ShellController controller) {
        shell = controller;
    }

    public Database database() { return database; }
    public DemoData demoData() { return demoData; }
    public AnalyticsService analyticsService() { return analyticsService; }
    public EventService eventService() { return eventService; }
    public VenueService venueService() { return venueService; }
    public BookingService bookingService() { return bookingService; }
    public TicketService ticketService() { return ticketService; }
    public SeatRecommendationService seatRecommendationService() { return recommendationService; }
    public long selectedEventId() { return selectedEventId; }
    public void setSelectedEventId(long id) { selectedEventId = id; }
    public void navigate(String page) { shell.navigate(page); }
    public void refresh() { shell.refresh(); }
    public void toast(String message, boolean error) { shell.toast(message, error); }

    public boolean compactSidebar() {
        String sql = "SELECT value FROM app_metadata WHERE key = 'compact_sidebar'";
        try (var connection = database.open(); var statement = connection.prepareStatement(sql);
             var rows = statement.executeQuery()) {
            return rows.next() && Boolean.parseBoolean(rows.getString(1));
        } catch (SQLException exception) {
            throw new IllegalStateException("Could not read sidebar settings.", exception);
        }
    }

    public void setCompactSidebar(boolean compact) {
        String sql = """
                INSERT INTO app_metadata(key, value) VALUES ('compact_sidebar', ?)
                ON CONFLICT(key) DO UPDATE SET value = excluded.value
                """;
        try (var connection = database.open(); var statement = connection.prepareStatement(sql)) {
            statement.setString(1, Boolean.toString(compact));
            statement.executeUpdate();
            shell.setCompact(compact);
        } catch (SQLException exception) {
            throw new IllegalStateException("Could not save sidebar settings.", exception);
        }
    }
}
