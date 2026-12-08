package com.eventsphere.controllers;

import com.eventsphere.AppContext;
import com.eventsphere.models.Booking;
import com.eventsphere.models.Customer;
import com.eventsphere.models.Event;
import com.eventsphere.models.EventStatus;
import com.eventsphere.models.PaymentStatus;
import com.eventsphere.models.Seat;
import com.eventsphere.models.SeatStatus;
import com.eventsphere.models.SeatingPosition;
import com.eventsphere.models.TicketCategory;
import javafx.application.Platform;
import javafx.geometry.Bounds;
import javafx.geometry.Pos;
import javafx.geometry.VPos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Spinner;
import javafx.scene.control.TextField;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

import static com.eventsphere.controllers.BookingUi.*;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.input.KeyEvent;
import javafx.scene.control.Tooltip;

public final class ReservationController {
    private static final String SELECTED = "seat-selected";

    private final AppContext app;
    private final ComboBox<Event> events = choices(Event::name, "Select an active event");
    private final Label eventDetails = text("", "muted");
    private final Label room = text("Seating chart", "section-title");
    private final Label availability = text("", "booking-count");
    private final VBox seatMap = new VBox(7);
    private final ScrollPane mapScroll = new ScrollPane(seatMap);
    private final Spinner<Integer> groupSize = new Spinner<>(1, 200, 2);
    private final ComboBox<Option<TicketCategory>> category = choices(Option::label, "Ticket category");
    private final ComboBox<SeatingPosition> position = choices(BookingUi::name, "Seating position");
    private final TextField budget = input("No limit");
    private final TextField customerName = input("Full name");
    private final TextField customerEmail = input("name@example.com");
    private final TextField customerPhone = input("09xx xxx xxxx");
    private final ComboBox<PaymentStatus> payment = choices(BookingUi::name, "Simulated payment status");
    private final Label seatSummary = text("", "muted");
    private final Label total = text("", "reservation-total");
    private final Label suggestion = text("", "booking-notice");
    private final Label result = text("", "booking-notice");
    private final Map<Long, Button> seatButtons = new HashMap<>();
    private final Set<Long> selection = new HashSet<>();
    private final Button clear;
    private final Button confirm;
    private final Button recommend;
    private List<Seat> seats = List.of();

    public ReservationController(AppContext app) {
        this.app = app;
        confirm = action("Confirm reservation", "button-primary", this::book);
        recommend = action("Find adjacent seats", "button-primary", this::recommendSeats);
        clear = action("Clear seats", "button-secondary", () -> {
            selection.clear();
            setNotice(suggestion, "", false);
            updateSelection();
        });
    }

    public Node view() {
        customerName.setId("reservation-customer-name");
        customerEmail.setId("reservation-customer-email");
        customerPhone.setId("reservation-customer-phone");
        category.getItems().add(new Option<>(null, "Any category"));
        for (TicketCategory value : TicketCategory.values()) {
            category.getItems().add(new Option<>(value, categoryName(value)));
        }
        category.getSelectionModel().selectFirst();
        position.getItems().setAll(SeatingPosition.values());
        position.setValue(SeatingPosition.CENTER);
        payment.getItems().setAll(PaymentStatus.values());
        payment.setValue(PaymentStatus.PAID);
        events.setPrefWidth(236);
        LocalDateTime now = LocalDateTime.now();
        events.getItems().setAll(app.eventService().list().stream()
                .filter(event -> event.status() == EventStatus.ACTIVE && event.endsAt().isAfter(now))
                .sorted(Comparator.comparing(Event::startsAt))
                .toList());

        VBox diagram = seatingPanel();
        diagram.setMinWidth(255);
        VBox details = detailsPanel();
        details.setMinWidth(285);
        details.setPrefWidth(302);
        var columns = new GridPane();
        columns.setHgap(16);
        columns.setVgap(12);
        columns.add(diagram, 0, 0);
        columns.add(details, 1, 0);
        var flexible = new ColumnConstraints();
        flexible.setHgrow(Priority.ALWAYS);
        var rail = new ColumnConstraints(302);
        columns.getColumnConstraints().addAll(flexible, rail);
        columns.widthProperty().addListener((property, before, after) -> {
            boolean stacked = after.doubleValue() < 850;
            rail.setMinWidth(stacked ? 0 : 302);
            rail.setPrefWidth(stacked ? 0 : 302);
            rail.setMaxWidth(stacked ? 0 : 302);
            columns.setHgap(stacked ? 0 : 16);
            GridPane.setColumnIndex(details, stacked ? 0 : 1);
            GridPane.setRowIndex(details, stacked ? 1 : 0);
        });
        VBox.setVgrow(columns, Priority.ALWAYS);
        GridPane.setVgrow(diagram, Priority.ALWAYS);
        Label eventLabel = text("Event", "booking-field-label");
        eventLabel.setLabelFor(events);
        Button bookings = action("View bookings", "button-secondary", () -> app.navigate("Bookings"));
        HBox top = row(12, eventLabel, events, spacer(), bookings);
        Event preferred = events.getItems().stream().filter(event -> event.id() == app.selectedEventId())
                .findFirst().orElse(null);
        if (preferred == null) {
            events.getSelectionModel().selectFirst();
        } else {
            events.setValue(preferred);
        }
        events.setOnAction(event -> loadEvent());
        loadEvent();
        VBox page = Ui.page("Seat reservations", "", columns);
        Node heading = page.getChildren().removeFirst();
        var header = new FlowPane(16, 6, heading, top);
        header.setAlignment(Pos.CENTER_LEFT);
        page.getChildren().addFirst(header);
        return page;
    }

    private VBox seatingPanel() {
        seatMap.setAlignment(Pos.TOP_CENTER);
        seatMap.setMinWidth(Region.USE_PREF_SIZE);
        mapScroll.setId("reservation-seat-viewport");
        seatMap.getStyleClass().add("seat-map");
        mapScroll.setFitToWidth(true);
        mapScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        mapScroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        mapScroll.setPrefViewportHeight(280);
        mapScroll.setMinHeight(155);
        mapScroll.setPannable(true);
        mapScroll.setAccessibleText("Seat map. Use arrow keys to move and Space to select.");
        VBox mapFrame = new VBox(5, Ui.stageEdge(), mapScroll);
        VBox.setVgrow(mapScroll, Priority.ALWAYS);
        VBox.setVgrow(mapFrame, Priority.ALWAYS);
        mapFrame.getStyleClass().add("seat-map-frame");

        FlowPane legend = new FlowPane(13, 6,
                legendItem("VIP", "seat-vip"), legendItem("Premium", "seat-premium"),
                legendItem("General admission", "seat-general-admission"), legendItem("Selected", SELECTED),
                legendItem("Reserved", "seat-reserved"), legendItem("Checked in", "seat-checked-in"));
        legend.getStyleClass().add("seat-legend");
        VBox sizeField = field("Group size", groupSize);
        sizeField.setPrefWidth(91);
        VBox categoryField = field("Preferred category", category);
        categoryField.setPrefWidth(140);
        VBox positionField = field("Preferred position", position);
        positionField.setPrefWidth(113);
        VBox budgetField = field("Max group budget (₱)", budget);
        budgetField.setPrefWidth(124);
        FlowPane preferences = new FlowPane(10, 8, sizeField, categoryField, positionField, budgetField);
        preferences.setRowValignment(VPos.BOTTOM);
        Button adjust = Ui.button("Find seats together  ▾", "button-secondary");
        preferences.setVisible(false);
        preferences.managedProperty().bind(preferences.visibleProperty());
        adjust.setOnAction(e -> {
            preferences.setVisible(!preferences.isVisible());
            adjust.setText(preferences.isVisible() ? "Find seats together  ▴" : "Find seats together  ▾");
        });
        VBox smart = new VBox(8, row(6, adjust, spacer(), recommend), preferences, suggestion);
        smart.getStyleClass().add("recommendation-panel");

        return card(row(8, room, spacer(), availability),
                eventDetails, mapFrame, legend, smart);
    }

    private VBox detailsPanel() {
        confirm.setMaxWidth(Double.MAX_VALUE);
        VBox summary = new VBox(5, row(5, text("Selected seats", "booking-field-label"), spacer(), clear), seatSummary);
        summary.getStyleClass().add("reservation-summary");
        VBox fields = new VBox(9, summary, field("Customer name", customerName),
                field("Email", customerEmail), field("Phone", customerPhone), field("Simulated payment", payment));
        ScrollPane form = new ScrollPane(fields);
        form.setFitToWidth(true);
        form.setMinHeight(130);
        form.setPrefViewportHeight(340);
        VBox.setVgrow(form, Priority.ALWAYS);
        return card(text("Booking details", "section-title"), form,
                row(7, text("Total", "booking-field-label"), spacer(), total), confirm, result);
    }

    private static HBox legendItem(String title, String style) {
        Region swatch = new Region();
        swatch.getStyleClass().addAll("legend-swatch", style);
        return row(5, swatch, text(title, "seat-legend-label"));
    }

    private void loadEvent() {
        Event event = events.getValue();
        selection.clear();
        setNotice(suggestion, "", false);
        setNotice(result, "", false);
        if (event == null) {
            seats = List.of();
            eventDetails.setText("Activate an event to start taking reservations.");
        } else {
            app.setSelectedEventId(event.id());
            seats = app.bookingService().seats(event.id());
            room.setText(event.venueName());
            eventDetails.setText(Ui.DATE_TIME.format(event.startsAt()));
        }
        renderSeats();
    }

    private void renderSeats() {
        seatMap.getChildren().clear();
        seatButtons.clear();
        selectedMapFocus = null;
        long available = seats.stream().filter(seat -> seat.status() == SeatStatus.AVAILABLE).count();
        availability.setText(available + " of " + seats.size() + " available");
        if (seats.isEmpty()) {
            seatMap.getChildren().add(text("No seats to display", "empty-state"));
            updateSelection();
            return;
        }

        Map<Integer, List<Seat>> rows = new TreeMap<>();
        for (Seat seat : seats) {
            rows.computeIfAbsent(seat.rowNumber(), ignored -> new ArrayList<>()).add(seat);
        }
        VBox blocks = new VBox(4);
        blocks.setAlignment(Pos.CENTER);
        blocks.setMinWidth(Region.USE_PREF_SIZE);
        for (List<Seat> rowSeats : rows.values()) {
            rowSeats.sort(Comparator.comparingInt(Seat::seatNumber));
            if (blocks.getChildren().isEmpty()) {
                HBox headers = row(5, text("", "tier-label"), text("", "seat-row-label"));
                for (int first = 0; first < rowSeats.size();) {
                    Seat start = rowSeats.get(first);
                    int end = first + 1;
                    while (end < rowSeats.size() && rowSeats.get(end).sectionId() == start.sectionId()
                            && rowSeats.get(end).seatNumber() == rowSeats.get(end - 1).seatNumber() + 1) end++;
                    Label section = text(start.sectionName(), "seat-section");
                    section.setAlignment(Pos.CENTER);
                    section.setWrapText(false);
                    double width = (end - first) * 33 - 5;
                    section.setPrefWidth(width);
                    section.setMinWidth(width);
                    tooltip(section, start.sectionName());
                    headers.getChildren().add(section);
                    if (end < rowSeats.size()) {
                        Region aisle = new Region();
                        aisle.getStyleClass().add("seat-aisle");
                        headers.getChildren().add(aisle);
                    }
                    first = end;
                }
                blocks.getChildren().add(headers);
            }
            Label rowName = text(rowSeats.getFirst().label().replaceFirst("[\\s-]*[0-9]+$", ""), "seat-row-label");
            rowName.setAlignment(Pos.CENTER);
            String band = switch (rowSeats.getFirst().category()) {
                case VIP -> "VIP";
                case PREMIUM -> "PREM";
                case GENERAL_ADMISSION -> "GA";
            };
            HBox seatRow = row(5, text(band, "tier-label"), rowName);
            seatRow.setAlignment(Pos.CENTER);
            Seat previous = null;
            for (Seat seat : rowSeats) {
                if (previous != null && (previous.sectionId() != seat.sectionId()
                        || previous.seatNumber() + 1 != seat.seatNumber())) {
                    Region aisle = new Region();
                    aisle.getStyleClass().add("seat-aisle");
                    seatRow.getChildren().add(aisle);
                }
                seatRow.getChildren().add(seatButton(seat));
                previous = seat;
            }
            blocks.getChildren().add(seatRow);
        }
        StackPane centered = new StackPane(blocks);
        centered.setMinWidth(Region.USE_PREF_SIZE);
        seatMap.getChildren().add(centered);
        for (Seat seat : seats) {
            Button button = seatButtons.get(seat.id());
            if (!button.isDisabled()) {
                setMapFocus(button);
                break;
            }
        }
        updateSelection();
    }

    private Button selectedMapFocus;

    private void setMapFocus(Button next) {
        if (selectedMapFocus != null) selectedMapFocus.setFocusTraversable(false);
        selectedMapFocus = next;
        next.setFocusTraversable(true);
    }

    private void moveFocus(Seat origin, KeyEvent event) {
        int dr = 0;
        int dc = 0;
        switch (event.getCode()) {
            case LEFT -> dc = -1;
            case RIGHT -> dc = 1;
            case UP -> dr = -1;
            case DOWN -> dr = 1;
            default -> { return; }
        }
        event.consume();
        Seat nearest = null;
        int distance = Integer.MAX_VALUE;
        for (Seat candidate : seats) {
            if (candidate.status() != SeatStatus.AVAILABLE) continue;
            int rows = candidate.rowNumber() - origin.rowNumber();
            int cols = candidate.seatNumber() - origin.seatNumber();
            int forward = rows * dr + cols * dc;
            if (rows * dc == 0 && cols * dr == 0 && forward > 0 && forward < distance) {
                nearest = candidate;
                distance = forward;
            }
        }
        if (nearest != null) {
            Button next = seatButtons.get(nearest.id());
            setMapFocus(next);
            next.requestFocus();
            scrollToSeat(nearest.id());
        }
    }

    private Button seatButton(Seat seat) {
        Button button = action(seat.seatNumber() + (seat.status() == SeatStatus.RESERVED ? "−" : seat.status() == SeatStatus.CHECKED_IN ? "‖" : ""), "chart-seat", () -> {
            if (!selection.add(seat.id())) {
                selection.remove(seat.id());
            }
            setNotice(suggestion, "", false);
            updateSelection();
        });
        String categoryStyle = "seat-" + seat.category().name().toLowerCase(Locale.ROOT).replace('_', '-');
        String statusStyle = "seat-" + seat.status().name().toLowerCase(Locale.ROOT).replace('_', '-');
        button.getStyleClass().addAll(categoryStyle, statusStyle);
        button.setDisable(seat.status() != SeatStatus.AVAILABLE);
        String description = seat.label() + " · " + seat.sectionName() + " · " + categoryName(seat.category())
                + " · " + Ui.money(seat.priceCentavos()) + " · " + name(seat.status());
        button.setFocusTraversable(false);
        button.setOnMousePressed(e -> setMapFocus(button));
        button.addEventFilter(KeyEvent.KEY_PRESSED, e -> moveFocus(seat, e));
        button.setAccessibleText(description);
        button.setTooltip(new Tooltip(description));
        seatButtons.put(seat.id(), button);
        return button;
    }

    private void recommendSeats() {
        try {
            long max = budget.getText().isBlank() ? Long.MAX_VALUE : parsePeso(budget.getText());
            List<Seat> found = app.seatRecommendationService().recommend(seats, groupSize.getValue(),
                    category.getValue().value(), max, position.getValue());
            if (found.isEmpty()) {
                setNotice(suggestion, "No adjacent seats match. Try a smaller group, another category, or a higher budget.", true);
                return;
            }
            selection.clear();
            found.forEach(seat -> selection.add(seat.id()));
            updateSelection();
            Platform.runLater(() -> scrollToSeat(found.getFirst().id()));
            setNotice(suggestion, (found.size() == 1 ? "Selected seat " : "Selected adjacent seats ") + seatLabels(found), false);
        } catch (RuntimeException problem) {
            setNotice(suggestion, problem.getMessage(), true);
        }
    }

    private void scrollToSeat(long seatId) {
        Button button = seatButtons.get(seatId);
        if (button == null || button.getScene() == null) {
            return;
        }
        Bounds bounds = seatMap.sceneToLocal(button.localToScene(button.getBoundsInLocal()));
        Bounds viewport = mapScroll.getViewportBounds();
        double verticalRange = seatMap.getHeight() - viewport.getHeight();
        if (verticalRange > 0) {
            double offset = mapScroll.getVvalue() * verticalRange;
            if (bounds.getMinY() < offset || bounds.getMaxY() > offset + viewport.getHeight())
                mapScroll.setVvalue(Math.clamp((bounds.getCenterY() - viewport.getHeight() / 2) / verticalRange, 0, 1));
        }
        double horizontalRange = seatMap.getWidth() - viewport.getWidth();
        if (horizontalRange > 0) {
            mapScroll.setHvalue(Math.clamp((bounds.getCenterX() - viewport.getWidth() / 2) / horizontalRange, 0, 1));
        }
    }

    private void updateSelection() {
        for (Map.Entry<Long, Button> entry : seatButtons.entrySet()) {
            Button button = entry.getValue();
            if (button.isDisabled()) continue;
            boolean picked = selection.contains(entry.getKey());
            if (picked == button.getStyleClass().contains(SELECTED)) continue;
            if (picked) button.getStyleClass().add(SELECTED);
            else button.getStyleClass().remove(SELECTED);
            String number = button.getText().replace("✓", "");
            button.setText(picked ? number + "✓" : number);
            button.setAccessibleText(button.getTooltip().getText() + (picked ? " · selected" : ""));
        }
        List<Seat> chosen = selectedSeats();
        seatSummary.setText(chosen.isEmpty() ? "Choose seats from the chart." : seatLabels(chosen) + "\n" +
                chosen.stream().collect(Collectors.groupingBy(Seat::category, TreeMap::new, Collectors.toList()))
                        .entrySet().stream().map(group -> group.getValue().size() + " × " +
                                categoryName(group.getKey()) + " · " + Ui.money(group.getValue().getFirst().priceCentavos()))
                        .collect(Collectors.joining("\n")));
        clear.setDisable(chosen.isEmpty());
        try {
            total.setText(Ui.money(totalPrice(chosen)));
            confirm.setDisable(events.getValue() == null || chosen.isEmpty());
        } catch (ArithmeticException exceedsLimit) {
            total.setText("Total exceeds price limit");
            confirm.setDisable(true);
        }
        recommend.setDisable(seats.stream().noneMatch(seat -> seat.status() == SeatStatus.AVAILABLE));
    }

    private List<Seat> selectedSeats() {
        return seats.stream().filter(seat -> selection.contains(seat.id()))
                .sorted(Comparator.comparingInt(Seat::rowNumber).thenComparingInt(Seat::seatNumber)).toList();
    }

    private void book() {
        Event event = events.getValue();
        List<Seat> chosen = selectedSeats();
        if (event == null || chosen.isEmpty()) {
            return;
        }
        setNotice(result, "", false);
        if (customerName.getText().isBlank()) {
            setNotice(result, "Enter the customer's name.", true);
            customerName.requestFocus();
            return;
        }
        if (customerEmail.getText().isBlank() && customerPhone.getText().isBlank()) {
            setNotice(result, "Enter an email address or phone number.", true);
            customerEmail.requestFocus();
            return;
        }
        try {
            Customer customer = new Customer(customerName.getText(), customerEmail.getText(), customerPhone.getText());
            String confirmation = event.name() + "\nSeats " + seatLabels(chosen) + "\nTotal " + Ui.money(totalPrice(chosen));
            if (!Ui.confirm("Confirm reservation", confirmation)) {
                return;
            }
            Booking booking = app.bookingService().book(event.id(), customer, chosen.stream().map(Seat::id).toList(), payment.getValue());
            loadEvent();
            customerName.clear();
            customerEmail.clear();
            customerPhone.clear();
            app.toast("Reservation saved · " + booking.reference(), false);
            setNotice(result, "Confirmed · " + booking.reference() + "\nTickets are ready in Bookings.", false);
        } catch (RuntimeException problem) {
            seats = app.bookingService().seats(event.id());
            selection.retainAll(seats.stream().filter(seat -> seat.status() == SeatStatus.AVAILABLE).map(Seat::id).toList());
            renderSeats();
            setNotice(result, problem.getMessage(), true);
        }
    }

    private static String seatLabels(List<Seat> seats) {
        return seats.stream().map(Seat::label).collect(Collectors.joining(", "));
    }

    private static long totalPrice(List<Seat> seats) {
        return seats.stream().mapToLong(Seat::priceCentavos).reduce(0L, Math::addExact);
    }

    static String categoryName(TicketCategory category) {
        return switch (category) {
            case VIP -> "VIP";
            case PREMIUM -> "Premium";
            case GENERAL_ADMISSION -> "General admission";
        };
    }

    static void setNotice(Label label, String message, boolean error) {
        boolean visible = message != null && !message.isBlank();
        label.setText(visible ? message : "");
        label.setManaged(visible);
        label.setVisible(visible);
        label.setMaxWidth(Double.MAX_VALUE);
        label.getStyleClass().removeAll("booking-notice-error", "booking-notice-success");
        label.getStyleClass().add(error ? "booking-notice-error" : "booking-notice-success");
    }
}
