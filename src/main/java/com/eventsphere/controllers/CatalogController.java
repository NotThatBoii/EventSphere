package com.eventsphere.controllers;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;

import com.eventsphere.AppContext;
import com.eventsphere.models.Event;
import com.eventsphere.models.EventStatus;
import com.eventsphere.models.TicketCategory;
import com.eventsphere.models.Venue;

import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.collections.FXCollections;
import javafx.collections.transformation.FilteredList;
import javafx.collections.transformation.SortedList;
import javafx.event.ActionEvent;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.geometry.VPos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Control;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Dialog;
import javafx.scene.control.DialogPane;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Window;
import javafx.util.StringConverter;
import java.time.format.TextStyle;
import java.util.Comparator;
import javafx.scene.control.Separator;
import javafx.scene.layout.FlowPane;
import javafx.collections.ListChangeListener;

public final class CatalogController {
    private static final DateTimeFormatter TIME_INPUT = DateTimeFormatter.ofPattern("HH:mm");
    private static final String ALL_STATUSES = "All statuses";
    private static final String CATALOG_CSS = CatalogController.class.getResource("/css/catalog.css").toExternalForm();

    private final AppContext app;

    public CatalogController(AppContext app) {
        this.app = app;
    }

    public void createEvent(Window owner) {
        editEvent(owner, null);
    }

    public Node events() {
        TableView<Event> table = Ui.table();
        TableColumn<Event, LocalDateTime> date = new TableColumn<>("Starts");
        date.setCellValueFactory(cell -> new ReadOnlyObjectWrapper<>(cell.getValue().startsAt()));
        date.setPrefWidth(72);
        date.setCellFactory(column -> new TableCell<>() {
            private final Label month = BookingUi.text("", "poster-kicker");
            private final Label day = BookingUi.text("", "calendar-day");
            private final VBox tile = new VBox(0, month, day);
            @Override protected void updateItem(LocalDateTime start, boolean empty) {
                super.updateItem(start, empty);
                if (!empty && start != null) {
                    month.setText(start.getMonth().getDisplayName(TextStyle.SHORT, Locale.ENGLISH)
                            .toUpperCase(Locale.ENGLISH));
                    day.setText(Integer.toString(start.getDayOfMonth()));
                    tile.setAlignment(Pos.CENTER_LEFT);
                    setGraphic(tile);
                } else setGraphic(null);
            }
        });
        table.getColumns().add(date);
        directoryColumn(table, "Event", Event::name, Event::venueName);
        Ui.column(table, "Category", Event::category, 115);
        table.getColumns().getLast().setVisible(false);
        Ui.column(table, "Venue", Event::venueName, 140);
        table.getColumns().getLast().setVisible(false);
        table.setTableMenuButtonVisible(true);
        statusColumn(table);
        table.setFixedCellSize(60);
        table.setPrefHeight(340);

        List<Event> events = app.eventService().list();
        FilteredList<Event> filtered = filteredTable(table, events, events.isEmpty()
                ? "No events yet. Use New event to schedule one." : "No events match these filters.");
        TextField search = search("Search by title, category, venue, or ID");
        ComboBox<String> status = new ComboBox<>();
        status.getItems().add(ALL_STATUSES);
        Arrays.stream(EventStatus.values()).map(CatalogController::statusName).forEach(status.getItems()::add);
        status.setValue(ALL_STATUSES);
        status.setAccessibleText("Filter event status");

        Runnable updateFilter = () -> {
            String needle = search.getText().strip().toLowerCase(Locale.ROOT);
            filtered.setPredicate(event -> matches(needle, event.name(), event.category(), event.venueName(),
                    Long.toString(event.id())) && (ALL_STATUSES.equals(status.getValue())
                    || statusName(event.status()).equals(status.getValue())));
        };
        search.textProperty().addListener((value, before, after) -> updateFilter.run());
        status.valueProperty().addListener((value, before, after) -> updateFilter.run());

        Button create = Ui.button("New event", "button-primary");
        create.setMinWidth(Region.USE_PREF_SIZE);
        create.setOnAction(action -> createEvent(create.getScene().getWindow()));
        HBox toolbar = toolbar(search, status, create);
        Label count = resultCount(filtered, "event");
        VBox tableCard = card(Ui.heading("Event lineup"), table, count);
        VBox details = card();
        table.getSelectionModel().selectedItemProperty().addListener((value, before, after) -> eventDetails(details, after));
        if (events.isEmpty()) {
            eventDetails(details, null);
        } else {
            events.stream().filter(event -> event.id() == app.selectedEventId()).findFirst()
                    .ifPresentOrElse(table.getSelectionModel()::select, table.getSelectionModel()::selectFirst);
        }

        return page("Events", "Create events, manage schedules, and set ticket prices.", toolbar, catalogPanels(tableCard, details, 54));
    }

    public Node venues() {
        TableView<Venue> table = Ui.table();
        directoryColumn(table, "Venue", Venue::name, Venue::location);
        table.setFixedCellSize(60);
        Ui.column(table, "Capacity", Venue::capacity, 76);
        table.setPrefHeight(198);

        List<Venue> venues = app.venueService().list();
        FilteredList<Venue> filtered = filteredTable(table, venues, venues.isEmpty()
                ? "No venues yet. Use New venue to configure one." : "No venues match this search.");
        TextField search = search("Search by venue name or location");
        search.textProperty().addListener((value, before, after) -> {
            String needle = after.strip().toLowerCase(Locale.ROOT);
            filtered.setPredicate(venue -> matches(needle, venue.name(), venue.location()));
        });
        Button create = Ui.button("New venue", "button-primary");
        create.setMinWidth(Region.USE_PREF_SIZE);
        create.setOnAction(action -> editVenue(create, null));
        HBox toolbar = toolbar(search, create);
        VBox tableCard = card(toolbar, table, resultCount(filtered, "venue"));
        VBox details = card();
        table.getSelectionModel().selectedItemProperty().addListener((value, before, after) -> venueDetails(details, after));
        if (venues.isEmpty()) {
            venueDetails(details, null);
        } else {
            table.getSelectionModel().selectFirst();
        }

        return page("Venues", "Configure seating capacity, aisle boundaries, and venue layouts.", catalogPanels(tableCard, details, 39));
    }

    private static <T> void directoryColumn(TableView<T> table, String name, Function<T, String> title,
                                             Function<T, String> subtitle) {
        TableColumn<T, T> column = new TableColumn<>(name);
        column.setPrefWidth(310);
        column.setComparator(Comparator.comparing(title, String.CASE_INSENSITIVE_ORDER));
        column.setCellValueFactory(cell -> new ReadOnlyObjectWrapper<>(cell.getValue()));
        column.setCellFactory(ignored -> new TableCell<>() {
            private final Label main = new Label();
            private final Label detail = Ui.muted("");
            private final VBox lines = new VBox(3, main, detail);
            @Override protected void updateItem(T item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setGraphic(null);
                    setAccessibleText(null);
                } else {
                    main.setText(title.apply(item));
                    main.getStyleClass().setAll("label", "list-main");
                    detail.setText(subtitle.apply(item));
                    lines.setAlignment(Pos.CENTER_LEFT);
                    setGraphic(lines);
                    setAccessibleText(main.getText() + " · " + detail.getText());
                }
            }
        });
        table.getColumns().add(column);
    }

    public Node settings() {
        CheckBox compact = new CheckBox("Use compact sidebar navigation");
        compact.setSelected(app.compactSidebar());
        compact.setOnAction(action -> {
            try {
                app.setCompactSidebar(compact.isSelected());
            } catch (RuntimeException failure) {
                compact.setSelected(!compact.isSelected());
                app.toast(message(failure), true);
            }
        });
        compact.getStyleClass().add("navigation-switch");
        VBox appearance = card(Ui.heading("Appearance"), new Separator(), compact);

        String path = app.database().path().toAbsolutePath().toString();
        TextField location = new TextField(path);
        location.setEditable(false);
        location.setAccessibleText("Database file location");
        HBox.setHgrow(location, Priority.ALWAYS);
        Button copy = Ui.button("Copy path", "button-secondary");
        copy.setOnAction(action -> {
            ClipboardContent content = new ClipboardContent();
            content.putString(path);
            boolean copied = Clipboard.getSystemClipboard().setContent(content);
            app.toast(copied ? "Database path copied." : "Could not copy the database path.", !copied);
        });
        HBox pathRow = new HBox(9, location, copy);
        VBox storage = card(Ui.heading("Local database"), wrappedMuted("EventSphere saves its records in this SQLite file."), pathRow);

        Button reset = Ui.button("Reset demonstration data", "button-danger");
        reset.setOnAction(action -> {
            if (Ui.confirm("Reset demonstration data?", "Restore the sample events, venues, reservations, and check-ins? "
                    + "Your records and the sample events or venues they use will be kept.")) {
                applyChange(() -> app.demoData().reset(), "Demonstration data restored.");
            }
        });
        VBox demo = card(Ui.heading("Demonstration data"), wrappedMuted("Refresh the sample records for a demonstration. "
                + "EventSphere keeps the records you created."), reset);
        demo.getStyleClass().add("reset-panel");
        return page("Settings", "Manage your workspace and local data.", appearance, storage, demo);
    }

    private void eventDetails(VBox card, Event event) {
        if (event == null) {
            card.getChildren().setAll(Ui.heading("Event details"), wrappedMuted("Select an event to view its details."));
            return;
        }

        Button edit = Ui.button("Edit", "button-secondary");
        edit.setDisable(event.status() == EventStatus.CANCELLED);
        edit.setOnAction(action -> editEvent(edit.getScene().getWindow(), event));
        Button cancel = Ui.button("Cancel event", "button-danger");
        cancel.setDisable(event.status() == EventStatus.CANCELLED || event.status() == EventStatus.COMPLETED);
        cancel.setOnAction(action -> {
            if (Ui.confirm("Cancel this event?", "Cancel " + event.name() + " and invalidate its unused tickets?")) {
                applyChange(() -> app.eventService().cancel(event.id()), "Event cancelled.");
            }
        });
        Button delete = Ui.button("Delete", "button-secondary");
        delete.setOnAction(action -> {
            if (Ui.confirm("Delete this event?", "Permanently delete " + event.name() + "?")) {
                applyChange(() -> app.eventService().delete(event.id()), "Event deleted.");
            }
        });

        Label title = Ui.heading(event.name());
        title.setWrapText(true);
        HBox actions = new HBox(8, edit, cancel, delete);
        actions.setAlignment(Pos.CENTER_RIGHT);
        title.getStyleClass().add("catalog-poster-title");
        VBox poster = new VBox(8, BookingUi.text(event.category().toUpperCase(Locale.ROOT), "poster-kicker"), title);
        poster.getStyleClass().add("poster-copy");
        title.maxWidthProperty().bind(poster.widthProperty().multiply(.57));
        Label summary = wrappedMuted("Event #" + event.id() + "  ·  " + event.category() + "  ·  "
                + event.venueName() + "  ·  " + event.capacity() + " seats");
        Label schedule = wrappedMuted("Starts " + Ui.DATE_TIME.format(event.startsAt()) + "  /  Ends " + Ui.DATE_TIME.format(event.endsAt()));
        String description = event.description();
        Label descriptionLabel = new Label(description == null ? "" : description);
        descriptionLabel.setWrapText(true);
        descriptionLabel.setVisible(!descriptionLabel.getText().isBlank());
        descriptionLabel.managedProperty().bind(descriptionLabel.visibleProperty());

        FlowPane pricing = new FlowPane(8, 8);
        for (TicketCategory category : TicketCategory.values()) {
            Long price = event.prices().get(category);
            if (price != null) {
                Label label = new Label(categoryName(category) + "  " + Ui.money(price));
                label.getStyleClass().addAll("catalog-category", categoryClass(category));
                pricing.getChildren().add(label);
            }
        }
        card.getChildren().setAll(StageArt.poster(poster), summary, schedule, descriptionLabel, Ui.heading("Ticket prices"), pricing, actions);
    }

    private void venueDetails(VBox card, Venue venue) {
        if (venue == null) {
            card.getChildren().setAll(Ui.heading("Seating preview"), wrappedMuted("Select a venue to preview its seating arrangement."));
            return;
        }

        Button edit = Ui.button("Edit", "button-secondary");
        edit.setOnAction(action -> editVenue(edit, venue));
        Button delete = Ui.button("Delete", "button-secondary");
        delete.setOnAction(action -> {
            if (Ui.confirm("Delete this venue?", "Permanently delete " + venue.name() + "?")) {
                applyChange(() -> app.venueService().delete(venue.id()), "Venue deleted.");
            }
        });

        Label summary = wrappedMuted(venue.location() + "  ·  " + venue.rows() + " rows  ·  "
                + venue.seatsPerRow() + " seats per row  ·  " + venue.sections().size() + " sections");
        Node preview = VenueLayoutEditor.preview(venue, app.venueService()::preview);
        card.getChildren().setAll(titleRow(Ui.heading(venue.name()), new HBox(8, edit, delete)), summary, preview);
    }

    private void editEvent(Window owner, Event event) {
        List<Venue> venues = app.venueService().list();
        if (venues.isEmpty()) {
            app.toast("Create a venue before adding an event.", true);
            return;
        }

        TextField name = input(event == null ? "" : event.name(), "Engineering Night");
        TextField category = input(event == null ? "" : event.category(), "Concert, conference, or festival");
        TextArea description = new TextArea(event == null ? "" : event.description());
        description.setPromptText("What should the organizers know about this event?");
        description.setWrapText(true);
        description.setPrefRowCount(2);
        ComboBox<Venue> venue = new ComboBox<>(FXCollections.observableArrayList(venues));
        venue.setMaxWidth(Double.MAX_VALUE);
        venue.setCellFactory(view -> displayCell(Venue::name));
        venue.setButtonCell(displayCell(Venue::name));
        Venue assigned = event == null ? venues.getFirst() : venues.stream().filter(item -> item.id() == event.venueId())
                .findFirst().orElse(venues.getFirst());
        venue.setValue(assigned);

        ComboBox<EventStatus> status = new ComboBox<>();
        status.setMaxWidth(Double.MAX_VALUE);
        status.setCellFactory(view -> displayCell(CatalogController::statusName));
        status.setButtonCell(displayCell(CatalogController::statusName));
        Arrays.stream(EventStatus.values()).filter(value -> value != EventStatus.CANCELLED).forEach(status.getItems()::add);
        status.setValue(event == null ? EventStatus.ACTIVE : event.status());

        LocalDateTime start = event == null ? LocalDateTime.of(LocalDate.now().plusDays(1), LocalTime.of(18, 0)) : event.startsAt();
        LocalDateTime end = event == null ? start.plusHours(2) : event.endsAt();
        DatePicker startDate = dateInput(start.toLocalDate());
        DatePicker endDate = dateInput(end.toLocalDate());
        TextField startTime = input(TIME_INPUT.format(start), "18:00");
        TextField endTime = input(TIME_INPUT.format(end), "20:00");
        startTime.setPrefWidth(85);
        endTime.setPrefWidth(85);
        HBox starts = new HBox(7, startDate, startTime);
        HBox ends = new HBox(7, endDate, endTime);
        HBox.setHgrow(startDate, Priority.ALWAYS);
        HBox.setHgrow(endDate, Priority.ALWAYS);
        startDate.setAccessibleText("Start date");
        endDate.setAccessibleText("End date");
        startTime.setAccessibleText("Start time in 24-hour format");
        endTime.setAccessibleText("End time in 24-hour format");

        Map<TicketCategory, TextField> prices = new EnumMap<>(TicketCategory.class);
        GridPane priceFields = columns(3);
        for (TicketCategory ticketCategory : TicketCategory.values()) {
            long price = event == null ? defaultPrice(ticketCategory) : event.prices().getOrDefault(ticketCategory, 0L);
            TextField field = input(BigDecimal.valueOf(price, 2).toPlainString(), "0.00");
            prices.put(ticketCategory, field);
            priceFields.add(field(categoryName(ticketCategory), field), ticketCategory.ordinal(), 0);
        }

        GridPane form = columns(2);
        form.add(field("Event name", name), 0, 0);
        form.add(field("Category", category), 1, 0);
        form.add(field("Venue", venue), 0, 1);
        form.add(field("Status", status), 1, 1);
        form.add(field("Starts (24-hour time)", starts), 0, 2);
        form.add(field("Ends (24-hour time)", ends), 1, 2);
        form.add(field("Description", description), 0, 3, 2, 1);
        VBox content = new VBox(15, form, Ui.heading("Ticket prices (PHP)"), priceFields);

        showEditor(owner, event == null ? "New event" : "Edit event", content, "Save event", () -> {
            Map<TicketCategory, Long> enteredPrices = new EnumMap<>(TicketCategory.class);
            prices.forEach((key, value) -> enteredPrices.put(key, readPrice(value, categoryName(key))));
            Venue selectedVenue = venue.getValue();
            LocalDateTime starting = readTime(startDate, startTime, "start");
            LocalDateTime ending = readTime(endDate, endTime, "end");
            Event saved = app.eventService().save(new Event(event == null ? 0 : event.id(), name.getText().strip(),
                    description.getText().strip(), category.getText().strip(), selectedVenue.id(), selectedVenue.name(),
                    starting, ending, status.getValue(), enteredPrices, selectedVenue.capacity()));
            app.setSelectedEventId(saved.id());
        }, event == null ? "Event created." : "Event updated.");
    }

    private void editVenue(Node owner, Venue venue) {
        TextField name = input(venue == null ? "" : venue.name(), "Cebu Innovation Hall");
        TextField location = input(venue == null ? "" : venue.location(), "Cebu City");
        GridPane identity = columns(2);
        identity.add(field("Venue name", name), 0, 0);
        identity.add(field("Location", location), 1, 0);
        VenueLayoutEditor layout = new VenueLayoutEditor(venue, app.venueService()::preview);
        VBox form = new VBox(15, identity, layout);

        showEditor(owner.getScene().getWindow(), venue == null ? "New venue" : "Edit venue", form, "Save venue", () -> {
            Venue draft = layout.draft(venue == null ? 0 : venue.id(), name.getText().strip(), location.getText().strip());
            app.venueService().save(draft);
        }, venue == null ? "Venue created." : "Venue updated.");
    }

    private void showEditor(Window window, String title, VBox content, String saveLabel, Runnable save, String success) {
        Dialog<Boolean> editor = new Dialog<>();
        editor.initOwner(window);
        editor.setTitle(title);
        editor.setResizable(true);
        DialogPane pane = editor.getDialogPane();
        pane.getStylesheets().setAll(window.getScene().getStylesheets());
        pane.getStylesheets().add(CATALOG_CSS);
        pane.getStyleClass().add("catalog-dialog");
        pane.setPrefWidth(Math.min(700, window.getWidth() - 38));
        pane.setPrefHeight(Math.min(610, window.getHeight() - 55));

        Label heading = Ui.heading(title);
        heading.getStyleClass().add("catalog-dialog-heading");
        pane.setHeader(heading);
        Label error = new Label();
        error.getStyleClass().add("catalog-error");
        error.setWrapText(true);
        error.setVisible(false);
        error.managedProperty().bind(error.visibleProperty());
        content.setPadding(new Insets(4, 13, 5, 0));
        ScrollPane scroll = new ScrollPane(content);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.getStyleClass().add("catalog-form-scroll");
        VBox.setVgrow(scroll, Priority.ALWAYS);
        pane.setContent(new VBox(8, error, scroll));

        ButtonType saveType = new ButtonType(saveLabel, ButtonBar.ButtonData.OK_DONE);
        pane.getButtonTypes().setAll(ButtonType.CANCEL, saveType);
        Node saveButton = pane.lookupButton(saveType);
        saveButton.getStyleClass().add("button-primary");
        saveButton.addEventFilter(ActionEvent.ACTION, action -> {
            try {
                save.run();
            } catch (RuntimeException failure) {
                error.setText(message(failure));
                error.setVisible(true);
                action.consume();
            }
        });
        editor.setResultConverter(type -> type == saveType);
        if (editor.showAndWait().orElse(false)) {
            app.toast(success, false);
            app.refresh();
        }
    }

    private void applyChange(Runnable action, String success) {
        try {
            action.run();
            app.toast(success, false);
            app.refresh();
        } catch (RuntimeException failure) {
            app.toast(message(failure), true);
        }
    }

    private static String message(RuntimeException error) {
        return error.getMessage() == null || error.getMessage().isBlank() ? "The operation could not be completed." : error.getMessage();
    }

    private static VBox page(String title, String description, Node... content) {
        VBox page = Ui.page(title, description, content);
        page.getStylesheets().add(CATALOG_CSS);
        return page;
    }

    private static VBox card(Node... children) {
        VBox card = new VBox(11, children);
        card.getStyleClass().add("card");
        return card;
    }

    private static GridPane catalogPanels(VBox list, VBox details, int listPercent) {
        GridPane panels = new GridPane();
        panels.setHgap(14);
        panels.setVgap(14);
        ColumnConstraints listColumn = new ColumnConstraints();
        ColumnConstraints previewColumn = new ColumnConstraints();
        listColumn.setPercentWidth(100);
        previewColumn.setPercentWidth(0);
        panels.getColumnConstraints().addAll(listColumn, previewColumn);
        panels.add(list, 0, 0);
        panels.add(details, 0, 1);
        GridPane.setValignment(list, VPos.TOP);
        GridPane.setValignment(details, VPos.TOP);

        panels.widthProperty().addListener((value, before, after) -> {
            boolean wide = after.doubleValue() >= 820;
            if (wide != (before.doubleValue() >= 820)) {
                listColumn.setPercentWidth(wide ? listPercent : 100);
                previewColumn.setPercentWidth(wide ? 100 - listPercent : 0);
                GridPane.setColumnIndex(details, wide ? 1 : 0);
                GridPane.setRowIndex(details, wide ? 0 : 1);
            }
        });
        return panels;
    }

    private static HBox titleRow(Label title, HBox actions) {
        title.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(title, Priority.ALWAYS);
        HBox row = new HBox(14, title, actions);
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    private static HBox toolbar(TextField search, Node... controls) {
        HBox toolbar = new HBox(9);
        toolbar.setAlignment(Pos.CENTER_LEFT);
        toolbar.getStyleClass().add("toolbar");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        toolbar.getChildren().addAll(search, spacer);
        toolbar.getChildren().addAll(controls);
        return toolbar;
    }

    private static TextField search(String prompt) {
        TextField search = new TextField();
        search.setPromptText(prompt);
        search.setAccessibleText(prompt);
        search.setPrefWidth(274);
        search.setMinWidth(155);
        return search;
    }

    static TextField input(String value, String hint) {
        TextField input = new TextField(value);
        input.setPromptText(hint);
        return input;
    }

    static VBox field(String text, Node control) {
        Label label = new Label(text);
        label.getStyleClass().add("field-label");
        if (control instanceof Control input) {
            label.setLabelFor(input);
            input.setMaxWidth(Double.MAX_VALUE);
        }
        return new VBox(5, label, control);
    }

    static GridPane columns(int count) {
        GridPane fields = new GridPane();
        fields.setHgap(12);
        fields.setVgap(9);
        for (int column = 0; column < count; column++) {
            ColumnConstraints grow = new ColumnConstraints();
            grow.setPercentWidth(100.0 / count);
            fields.getColumnConstraints().add(grow);
        }
        return fields;
    }

    static Label wrappedMuted(String text) {
        Label label = Ui.muted(text);
        label.setWrapText(true);
        return label;
    }

    private static <T> FilteredList<T> filteredTable(TableView<T> table, List<T> rows, String emptyMessage) {
        FilteredList<T> filtered = new FilteredList<>(FXCollections.observableArrayList(rows));
        SortedList<T> sorted = new SortedList<>(filtered);
        sorted.comparatorProperty().bind(table.comparatorProperty());
        table.setItems(sorted);
        Label empty = wrappedMuted(emptyMessage);
        empty.getStyleClass().add("empty-state");
        table.setPlaceholder(empty);
        return filtered;
    }

    private static <T> Label resultCount(FilteredList<T> rows, String singular) {
        Label count = Ui.muted("");
        Runnable update = () -> count.setText(rows.size() + " " + singular + (rows.size() == 1 ? "" : "s"));
        update.run();
        rows.addListener((ListChangeListener<T>) change -> update.run());
        return count;
    }

    private static boolean matches(String needle, String... fields) {
        Predicate<String> contains = text -> text != null && text.toLowerCase(Locale.ROOT).contains(needle);
        return Arrays.stream(fields).anyMatch(contains);
    }

    private static void statusColumn(TableView<Event> table) {
        TableColumn<Event, EventStatus> status = new TableColumn<>("Status");
        status.setPrefWidth(102);
        status.setCellValueFactory(cell -> new ReadOnlyObjectWrapper<>(cell.getValue().status()));
        status.setCellFactory(column -> new TableCell<>() {
            @Override
            protected void updateItem(EventStatus value, boolean empty) {
                super.updateItem(value, empty);
                if (empty || value == null) {
                    setGraphic(null);
                } else {
                    Label badge = new Label(statusName(value));
                    badge.getStyleClass().addAll("badge", "catalog-status", "catalog-status-" + value.name().toLowerCase(Locale.ROOT));
                    setGraphic(badge);
                }
            }
        });
        table.getColumns().add(status);
    }

    private static <T> ListCell<T> displayCell(Function<T, String> label) {
        return new ListCell<>() {
            @Override
            protected void updateItem(T value, boolean empty) {
                super.updateItem(value, empty);
                setText(empty || value == null ? null : label.apply(value));
            }
        };
    }

    private static DatePicker dateInput(LocalDate value) {
        DatePicker date = new DatePicker(value);
        date.setPromptText("YYYY-MM-DD");
        date.setMaxWidth(Double.MAX_VALUE);
        date.setConverter(new StringConverter<>() {
            @Override
            public String toString(LocalDate day) {
                return day == null ? "" : day.toString();
            }

            @Override
            public LocalDate fromString(String input) {
                return input == null || input.isBlank() ? null : LocalDate.parse(input.strip());
            }
        });
        return date;
    }

    private static LocalDateTime readTime(DatePicker date, TextField time, String part) {
        try {
            LocalDate day = date.getConverter().fromString(date.getEditor().getText());
            String clock = time.getText().strip();
            if (day != null && clock.matches("(?:[01]\\d|2[0-3]):[0-5]\\d")) {
                return LocalDateTime.of(day, LocalTime.parse(clock, TIME_INPUT));
            }
        } catch (DateTimeParseException ignored) {
            // Present the same form guidance for malformed dates and times.
        }
        throw new IllegalArgumentException("Enter a valid " + part + " date and a 24-hour time such as 18:30.");
    }

    private static long readPrice(TextField field, String category) {
        try {
            BigDecimal price = new BigDecimal(field.getText().strip());
            if (price.signum() >= 0) {
                return price.movePointRight(2).longValueExact();
            }
        } catch (ArithmeticException | NumberFormatException ignored) {
            // A price can have at most two non-zero decimal places.
        }
        throw new IllegalArgumentException("Enter a valid " + category + " ticket price, with up to two decimal places.");
    }

    private static long defaultPrice(TicketCategory category) {
        return switch (category) {
            case VIP -> 95_000;
            case PREMIUM -> 65_000;
            case GENERAL_ADMISSION -> 38_000;
        };
    }

    static String categoryName(TicketCategory category) {
        return switch (category) {
            case VIP -> "VIP";
            case PREMIUM -> "Premium";
            case GENERAL_ADMISSION -> "General admission";
        };
    }

    static String categoryClass(TicketCategory category) {
        return "catalog-category-" + category.name().toLowerCase(Locale.ROOT).replace('_', '-');
    }

    private static String statusName(EventStatus status) {
        String name = status.name().toLowerCase(Locale.ROOT);
        return Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }
}
