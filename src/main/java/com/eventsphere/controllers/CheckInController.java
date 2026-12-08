package com.eventsphere.controllers;

import com.eventsphere.AppContext;
import com.eventsphere.models.CheckInResult;
import com.eventsphere.models.Event;
import com.eventsphere.models.Seat;
import com.eventsphere.models.SeatStatus;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.util.Comparator;
import java.util.List;

import static com.eventsphere.controllers.BookingUi.*;
import javafx.scene.control.ProgressBar;
import javafx.css.PseudoClass;

public final class CheckInController {
    private final AppContext app;
    private final ComboBox<Option<Long>> events = choices(Option::label, "Filter by event");
    private final TextField ticketId = input("Enter a ticket ID");
    private final Label status = text("Ready to validate", "section-title");
    private final Label explanation = text("Enter a ticket ID to look up its status.", "muted");
    private final Label checkedIn = text("0", "checkin-stat-value");
    private final Label expected = text("0", "checkin-stat-value");
    private final Label symbol = text("◇", "checkin-symbol");
    private final VBox resultPanel = card(symbol, status, explanation);
    private final ProgressBar arrivals = new ProgressBar(0);
    private final Button validate;
    private final Button checkIn;
    private List<Event> allEvents;

    public CheckInController(AppContext app) {
        this.app = app;
        validate = action("Validate ticket", "button-secondary", this::validate);
        checkIn = action("Check in attendee", "button-primary", this::checkIn);
    }

    public Node view() {
        ticketId.setId("check-in-ticket-id");
        allEvents = app.eventService().list().stream().sorted(Comparator.comparing(Event::startsAt)).toList();
        events.getItems().add(new Option<>(0L, "All events"));
        allEvents.forEach(event -> events.getItems().add(new Option<>(event.id(), event.name())));
        events.setValue(events.getItems().stream().filter(event -> event.value() == app.selectedEventId())
                .findFirst().orElse(events.getItems().getFirst()));
        events.setOnAction(event -> {
            clearResult();
            updateCounts();
        });

        ticketId.textProperty().addListener((observable, oldText, newText) -> clearResult());
        ticketId.setOnAction(event -> validate());
        VBox console = card(text("Ticket lookup", "section-title"),
                field("Expected event", events), field("Ticket ID", ticketId), row(8, validate, checkIn));
        HBox.setHgrow(console, Priority.ALWAYS);

        resultPanel.getStyleClass().add("checkin-result");
        resultPanel.setPrefWidth(350);
        HBox main = new HBox(16, console, resultPanel);
        clearResult();
        updateCounts();
        return Ui.page("Ticket check-in", "Verify ticket IDs and record attendee arrivals.", stats(), main);
    }

    private HBox stats() {
        VBox arrived = card(text("Checked in", "booking-field-label"), checkedIn);
        VBox issued = card(text("Expected attendees", "booking-field-label"), expected);
        arrived.setMaxWidth(Double.MAX_VALUE);
        issued.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(arrived, Priority.ALWAYS);
        HBox.setHgrow(issued, Priority.ALWAYS);
        arrivals.setMaxWidth(Double.MAX_VALUE);
        VBox progress = card(text("Arrivals", "booking-field-label"), arrivals);
        progress.setPrefWidth(240);
        return row(16, arrived, issued, progress);
    }

    private void clearResult() {
        symbol.setText("◇");
        styleResult(false, false);
        status.setText("Ready to validate");
        explanation.setText("Enter a ticket ID to look up its status.");
        status.getStyleClass().removeAll("checkin-ok", "checkin-failed");
        validate.setDisable(ticketId.getText().isBlank());
        checkIn.setDisable(true);
    }

    private void updateCounts() {
        long eventId = events.getValue().value();
        long arrived = 0;
        long issued = 0;
        for (Event event : allEvents) {
            if (eventId != 0 && event.id() != eventId) {
                continue;
            }
            for (Seat seat : app.bookingService().seats(event.id())) {
                if (seat.status() == SeatStatus.CHECKED_IN) {
                    arrived++;
                }
                if (seat.status() != SeatStatus.AVAILABLE) {
                    issued++;
                }
            }
        }
        arrivals.setProgress(issued == 0 ? 0 : (double) arrived / issued);
        checkedIn.setText(Long.toString(arrived));
        expected.setText(Long.toString(issued));
    }

    private void validate() {
        if (ticketId.getText().isBlank()) {
            return;
        }
        try {
            showResult(app.ticketService().validate(events.getValue().value(), ticketId.getText().trim()));
        } catch (RuntimeException problem) {
            app.toast(problem.getMessage(), true);
        }
    }

    private void checkIn() {
        try {
            CheckInResult result = app.ticketService().checkIn(events.getValue().value(), ticketId.getText().trim());
            showResult(result);
            updateCounts();
            if (result.status() == CheckInResult.Status.CHECKED_IN) {
                app.toast(result.message(), false);
            }
        } catch (RuntimeException problem) {
            app.toast(problem.getMessage(), true);
        }
    }

    private void styleResult(boolean accepted, boolean rejected) {
        resultPanel.pseudoClassStateChanged(PseudoClass.getPseudoClass("accepted"), accepted);
        resultPanel.pseudoClassStateChanged(PseudoClass.getPseudoClass("rejected"), rejected);
    }

    private void showResult(CheckInResult result) {
        status.setText(switch (result.status()) {
            case VALID -> "Valid ticket";
            case INVALID -> "Ticket ID not found";
            case CANCELLED -> "Ticket cancelled";
            case ALREADY_USED -> "Attendee already checked in";
            case EVENT_MISMATCH -> "Ticket belongs to another event";
            case CHECKED_IN -> "Check-in complete";
        });
        boolean accepted = result.status() == CheckInResult.Status.VALID || result.status() == CheckInResult.Status.CHECKED_IN;
        status.getStyleClass().removeAll("checkin-ok", "checkin-failed");
        status.getStyleClass().add(accepted ? "checkin-ok" : "checkin-failed");
        symbol.setText(switch (result.status()) {
            case VALID -> "✓";
            case CHECKED_IN -> "✓✓";
            case ALREADY_USED, EVENT_MISMATCH -> "!";
            default -> "×";
        });
        styleResult(accepted, !accepted);
        explanation.setText(result.message());
        checkIn.setDisable(result.status() != CheckInResult.Status.VALID);
    }
}
