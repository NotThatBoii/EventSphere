package com.eventsphere.controllers;

import com.eventsphere.AppContext;
import com.eventsphere.models.Booking;
import com.eventsphere.models.BookingStatus;
import com.eventsphere.models.Event;
import com.eventsphere.models.Ticket;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.collections.transformation.SortedList;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static com.eventsphere.controllers.BookingUi.*;

public final class BookingController {
    private final AppContext app;
    private final ObservableList<Booking> records = FXCollections.observableArrayList();
    private final FilteredList<Booking> matches = new FilteredList<>(records);
    private final TableView<Booking> table = Ui.table();
    private final TextField search = input("Search reference, customer or event");
    private final ComboBox<Option<Long>> events = choices(Option::label, "Filter bookings by event");
    private final ComboBox<Option<BookingStatus>> statuses = choices(Option::label, "Filter bookings by status");
    private final Label count = text("", "booking-count");
    private final Label detailTitle = text("No booking selected", "section-title");
    private final Label contact = text("", "muted");
    private final Label seats = text("", "muted");
    private final Button preview;
    private final Button cancel;
    private List<Ticket> selectedTickets = List.of();

    public BookingController(AppContext app) {
        this.app = app;
        preview = action("View tickets", "button-primary", this::previewTickets);
        cancel = action("Cancel booking", "button-danger", this::cancelSelected);
    }

    public Node view() {
        search.setPrefWidth(275);
        search.setAccessibleText("Search bookings");
        events.getItems().add(new Option<>(0L, "All events"));
        app.eventService().list().stream().sorted(Comparator.comparing(Event::name))
                .forEach(event -> events.getItems().add(new Option<>(event.id(), event.name())));
        events.getSelectionModel().selectFirst();
        statuses.getItems().add(new Option<>(null, "All statuses"));
        for (BookingStatus status : BookingStatus.values()) {
            statuses.getItems().add(new Option<>(status, name(status)));
        }
        statuses.getSelectionModel().selectFirst();
        search.textProperty().addListener((observable, before, after) -> applyFilters());
        events.setOnAction(event -> applyFilters());
        statuses.setOnAction(event -> applyFilters());
        Button reserve = action("New reservation", "button-primary", () -> app.navigate("Reservations"));
        var toolbar = new javafx.scene.layout.FlowPane(8, 8, search, events, statuses, reserve);
        toolbar.getStyleClass().add("toolbar");

        configureTable();
        VBox details = card(detailTitle, contact, seats, row(8, preview, cancel));
        details.getStyleClass().add("booking-detail");
        refreshRecords();
        return Ui.page("Bookings", "", toolbar,
                card(row(8, text("Reservation history", "section-title"), spacer(), count), table), details);
    }

    private void configureTable() {
        Ui.column(table, "Reference", Booking::reference, 158);
        Ui.column(table, "Customer", Booking::customerName, 130);
        Ui.column(table, "Event", Booking::eventName, 180);
        Ui.column(table, "Seats", Booking::seatCount, 52);
        Ui.column(table, "Total", booking -> Ui.money(booking.totalCentavos()), 84);
        Ui.column(table, "Booked", booking -> Ui.DATE_TIME.format(booking.bookedAt()), 155);
        statusColumn("Payment", Booking::paymentStatus, 92);
        statusColumn("Status", Booking::status, 102);
        table.setPlaceholder(text("No bookings match the selected filters.", "empty-state"));
        table.getStyleClass().add("booking-table");
        table.setPrefHeight(268);
        table.setFixedCellSize(44);
        SortedList<Booking> ordered = new SortedList<>(matches);
        ordered.comparatorProperty().bind(table.comparatorProperty());
        table.setItems(ordered);
        table.getSelectionModel().selectedItemProperty().addListener((observable, previous, booking) -> showBooking(booking));
        table.setOnMouseClicked(event -> {
            if (event.getClickCount() == 2 && !preview.isDisabled()) {
                previewTickets();
            }
        });
    }

    private <T extends Enum<T>> void statusColumn(String title, Function<Booking, T> value, double width) {
        TableColumn<Booking, T> column = new TableColumn<>(title);
        column.setCellValueFactory(cell -> new ReadOnlyObjectWrapper<>(value.apply(cell.getValue())));
        column.setCellFactory(ignored -> new TableCell<>() {
            @Override
            protected void updateItem(T item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setGraphic(null);
                    return;
                }
                Label badge = text(name(item), "booking-badge");
                badge.getStyleClass().add("booking-badge-" + item.name().toLowerCase(Locale.ROOT));
                setGraphic(badge);
            }
        });
        column.setPrefWidth(width);
        table.getColumns().add(column);
    }

    private void refreshRecords() {
        Booking selected = table.getSelectionModel().getSelectedItem();
        records.setAll(app.bookingService().list().stream()
                .sorted(Comparator.comparing(Booking::bookedAt).reversed().thenComparing(Booking::id, Comparator.reverseOrder()))
                .toList());
        applyFilters();
        if (selected != null) {
            table.getItems().stream().filter(booking -> booking.id() == selected.id()).findFirst()
                    .ifPresent(booking -> table.getSelectionModel().select(booking));
        }
        showBooking(table.getSelectionModel().getSelectedItem());
    }

    private void applyFilters() {
        String term = search.getText().strip().toLowerCase(Locale.ROOT);
        long eventId = events.getValue().value();
        BookingStatus status = statuses.getValue().value();
        matches.setPredicate(booking -> (eventId == 0 || booking.eventId() == eventId)
                && (status == null || booking.status() == status) && contains(booking, term));
        count.setText(matches.size() + (matches.size() == 1 ? " booking" : " bookings"));
        if (table.getSelectionModel().isEmpty() && !matches.isEmpty()) {
            table.getSelectionModel().selectFirst();
        }
    }

    private static boolean contains(Booking booking, String term) {
        return String.join(" ", booking.reference(), booking.customerName(), booking.eventName(), booking.email(), booking.phone())
                .toLowerCase(Locale.ROOT).contains(term);
    }

    private void showBooking(Booking booking) {
        selectedTickets = booking == null ? List.of() : app.ticketService().list(booking.id());
        preview.setDisable(selectedTickets.isEmpty());
        cancel.setDisable(booking == null || booking.status() != BookingStatus.CONFIRMED);
        detailTitle.setText(booking == null ? "No booking selected" : booking.reference() + "  ·  " + booking.customerName());
        contact.setText(booking == null ? "" : Stream.of(booking.email(), booking.phone())
                .filter(value -> value != null && !value.isBlank()).collect(Collectors.joining("  ·  ")));
        seats.setText(selectedTickets.stream().map(ticket -> ticket.seatLabel() + " " + ReservationController.categoryName(ticket.category()))
                .collect(Collectors.joining("  ·  ")));
        contact.setManaged(booking != null);
        seats.setManaged(!selectedTickets.isEmpty());
    }

    private void previewTickets() {
        if (!selectedTickets.isEmpty()) {
            new BookingTicketPreview(app).show(table, selectedTickets);
        }
    }

    private void cancelSelected() {
        Booking booking = table.getSelectionModel().getSelectedItem();
        if (booking == null || !Ui.confirm("Cancel " + booking.reference() + "?",
                "Unused seats will become available and their tickets will be invalidated. Checked-in tickets remain in attendance history.")) {
            return;
        }
        try {
            app.bookingService().cancel(booking.id());
            app.toast("Booking cancelled · " + booking.reference(), false);
            refreshRecords();
        } catch (RuntimeException problem) {
            app.toast(problem.getMessage(), true);
        }
    }
}
