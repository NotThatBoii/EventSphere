package com.eventsphere.controllers;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import com.eventsphere.models.Seat;
import com.eventsphere.models.SeatingSection;
import com.eventsphere.models.TicketCategory;
import com.eventsphere.models.Venue;
import com.eventsphere.services.VenueService;

import javafx.animation.PauseTransition;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.text.TextAlignment;
import javafx.util.Duration;

final class VenueLayoutEditor extends VBox {
    private static final int DEFAULT_ROWS = 8;
    private static final int DEFAULT_SEATS = 14;
    private static final int SEAT_WIDTH = 25;
    private static final int SEAT_GAP = 3;
    private static final int AISLE_GAP = 10;
    private static final int ROW_LABEL_WIDTH = 24;

    private record SectionFields(TextField name, TextField lastSeat) {}

    private final TextField rows;
    private final TextField seatsPerRow;
    private final Function<Venue, List<Seat>> generator;
    private final List<SectionFields> sections = new ArrayList<>();
    private final VBox sectionRows = new VBox(7);
    private final VBox previewHolder = new VBox();
    private final PauseTransition previewDelay = new PauseTransition(Duration.millis(130));
    private int sectionNumber = 1;

    VenueLayoutEditor(Venue venue, Function<Venue, List<Seat>> generator) {
        super(10);
        this.generator = generator;
        rows = number(venue == null ? DEFAULT_ROWS : venue.rows());
        seatsPerRow = number(venue == null ? DEFAULT_SEATS : venue.seatsPerRow());
        GridPane dimensions = CatalogController.columns(2);
        dimensions.add(CatalogController.field("Rows (" + VenueService.MIN_ROWS + "–" + VenueService.MAX_ROWS + ")", rows), 0, 0);
        dimensions.add(CatalogController.field("Seats per row (" + VenueService.MIN_SEATS_PER_ROW + "–"
                + VenueService.MAX_SEATS_PER_ROW + ")", seatsPerRow), 1, 0);

        if (venue == null) {
            addFields("Left", 4);
            addFields("Center", 10);
            addFields("Right", DEFAULT_SEATS);
        } else {
            for (SeatingSection section : venue.sections()) {
                addFields(section.name(), section.lastSeat());
            }
        }

        Label title = Ui.heading("Sections and aisles");
        HBox.setHgrow(title, Priority.ALWAYS);
        title.setMaxWidth(Double.MAX_VALUE);
        Button add = Ui.button("Add section", "button-secondary");
        add.setOnAction(action -> splitLastSection());
        HBox sectionsHeader = new HBox(10, title, add);
        sectionsHeader.setAlignment(Pos.CENTER_LEFT);

        Label help = CatalogController.wrappedMuted("Sections fill each row from left to right. Set the last seat of "
                + "each section to place an aisle before the next one. The final section reaches the end of the row.");
        getChildren().setAll(dimensions, sectionsHeader, help, sectionRows, Ui.heading("Seating preview"), previewHolder);

        previewDelay.setOnFinished(action -> refreshPreview());
        rows.textProperty().addListener((value, before, after) -> previewDelay.playFromStart());
        seatsPerRow.textProperty().addListener((value, before, after) -> {
            if (!sections.isEmpty()) {
                sections.getLast().lastSeat().setText(after);
            }
            previewDelay.playFromStart();
        });
        rebuildSectionRows();
        refreshPreview();
    }

    Venue draft(long id, String name, String location) {
        int rowCount = inRange(rows, "Rows", VenueService.MIN_ROWS, VenueService.MAX_ROWS);
        int seats = inRange(seatsPerRow, "Seats per row", VenueService.MIN_SEATS_PER_ROW, VenueService.MAX_SEATS_PER_ROW);
        List<SeatingSection> ranges = new ArrayList<>();
        int first = 1;
        for (SectionFields section : sections) {
            String sectionName = section.name().getText().strip();
            if (sectionName.isBlank()) {
                throw new IllegalArgumentException("Name each seating section.");
            }
            int last = integer(section.lastSeat(), "Section end seat");
            if (last < first || last > seats) {
                throw new IllegalArgumentException("Section boundaries must increase and stay within the row.");
            }
            ranges.add(new SeatingSection(0, sectionName, first, last));
            first = last + 1;
        }
        if (first != seats + 1) {
            throw new IllegalArgumentException("The sections must cover each seat in the row.");
        }
        return new Venue(id, name, location, rowCount, seats, ranges);
    }

    static Node preview(Venue venue, Function<Venue, List<Seat>> generator) {
        List<Seat> seats = generator.apply(venue);
        Map<Integer, Map<Integer, Seat>> rows = new LinkedHashMap<>();
        for (Seat seat : seats) {
            rows.computeIfAbsent(seat.rowNumber(), key -> new LinkedHashMap<>()).put(seat.seatNumber(), seat);
        }

        Label stage = new Label("STAGE");
        stage.getStyleClass().add("catalog-stage");
        stage.setAlignment(Pos.CENTER);
        stage.setPrefWidth(Math.min(330, venue.seatsPerRow() * SEAT_WIDTH));

        HBox titles = seatingRow("");
        for (SeatingSection section : venue.sections()) {
            Label title = CatalogController.wrappedMuted(section.name());
            title.setAlignment(Pos.CENTER);
            title.setTextAlignment(TextAlignment.CENTER);
            title.setTooltip(new Tooltip(section.name()));
            title.getStyleClass().add("catalog-section-title");
            int count = section.lastSeat() - section.firstSeat() + 1;
            fixedWidth(title, count * SEAT_WIDTH + (count - 1) * SEAT_GAP);
            titles.getChildren().add(title);
        }

        VBox seating = new VBox(4, titles);
        for (Map<Integer, Seat> seatsInRow : rows.values()) {
            Seat firstSeat = seatsInRow.values().iterator().next();
            String rowLabel = firstSeat.label().split("[^A-Za-z]", 2)[0];
            HBox row = seatingRow(rowLabel);
            for (SeatingSection section : venue.sections()) {
                HBox sectionSeats = new HBox(SEAT_GAP);
                for (int number = section.firstSeat(); number <= section.lastSeat(); number++) {
                    Seat seat = seatsInRow.get(number);
                    if (seat != null) {
                        Label tile = new Label(Integer.toString(number));
                        tile.setAccessibleText(seat.label() + ", " + CatalogController.categoryName(seat.category()));
                        tile.setAlignment(Pos.CENTER);
                        tile.getStyleClass().addAll("catalog-seat", CatalogController.categoryClass(seat.category()));
                        fixedWidth(tile, SEAT_WIDTH);
                        sectionSeats.getChildren().add(tile);
                    }
                }
                row.getChildren().add(sectionSeats);
            }
            seating.getChildren().add(row);
        }

        VBox map = new VBox(8, stage, seating);
        map.setAlignment(Pos.TOP_CENTER);
        seating.setMaxWidth(Region.USE_PREF_SIZE);
        map.setMinWidth(Region.USE_PREF_SIZE);
        map.setPadding(new Insets(9, 10, 10, 10));
        ScrollPane scroll = new ScrollPane(map);
        scroll.setFitToWidth(true);
        scroll.setPannable(true);
        scroll.setAccessibleText("Seating arrangement preview");
        scroll.setPrefViewportHeight(Math.min(270, 84 + rows.size() * 26));
        scroll.getStyleClass().add("catalog-seat-scroll");
        FlowPane legend = new FlowPane(7, 5);
        for (TicketCategory category : TicketCategory.values()) {
            Label label = new Label(CatalogController.categoryName(category));
            label.getStyleClass().addAll("catalog-category", CatalogController.categoryClass(category));
            legend.getChildren().add(label);
        }
        return new VBox(8, scroll, legend);
    }

    private void addFields(String name, int lastSeat) {
        TextField nameField = CatalogController.input(name, "Section name");
        TextField lastField = number(lastSeat);
        nameField.textProperty().addListener((value, before, after) -> previewDelay.playFromStart());
        lastField.textProperty().addListener((value, before, after) -> previewDelay.playFromStart());
        sections.add(new SectionFields(nameField, lastField));
    }

    private void splitLastSection() {
        try {
            Venue current = draft(0, "Preview", "Preview");
            SeatingSection last = current.sections().getLast();
            if (last.firstSeat() == last.lastSeat()) {
                throw new IllegalArgumentException("Expand the final section to at least two seats before adding an aisle.");
            }
            sections.getLast().lastSeat().setText(Integer.toString((last.firstSeat() + last.lastSeat()) / 2));
            String name;
            do {
                name = "Section " + sectionNumber++;
            } while (hasSectionName(name));
            addFields(name, last.lastSeat());
            rebuildSectionRows();
            refreshPreview();
        } catch (IllegalArgumentException error) {
            showPreviewError(error.getMessage());
        }
    }

    private boolean hasSectionName(String name) {
        return sections.stream().anyMatch(section -> name.equalsIgnoreCase(section.name().getText().strip()));
    }

    private void rebuildSectionRows() {
        sectionRows.getChildren().clear();
        for (SectionFields section : sections) {
            int index = sections.indexOf(section) + 1;
            boolean last = section == sections.getLast();
            section.lastSeat().setEditable(!last);
            section.lastSeat().setPrefWidth(84);
            section.lastSeat().setAccessibleText("Last seat of section " + index);
            section.name().setAccessibleText("Name of section " + index);
            HBox.setHgrow(section.name(), Priority.ALWAYS);
            Label endLabel = Ui.muted("Last seat");
            endLabel.setLabelFor(section.lastSeat());
            Button remove = Ui.button("Remove", "button-secondary");
            remove.setAccessibleText("Remove section " + index);
            remove.setDisable(sections.size() == 1);
            remove.setOnAction(action -> {
                sections.remove(section);
                sections.getLast().lastSeat().setText(seatsPerRow.getText());
                rebuildSectionRows();
                refreshPreview();
            });
            HBox sectionRow = new HBox(8, section.name(), endLabel, section.lastSeat(), remove);
            sectionRow.setAlignment(Pos.CENTER_LEFT);
            sectionRows.getChildren().add(sectionRow);
        }
    }

    private void refreshPreview() {
        try {
            previewHolder.getChildren().setAll(preview(draft(0, "Preview", "Preview"), generator));
        } catch (RuntimeException error) {
            showPreviewError(error.getMessage() == null ? "Correct the layout to see a preview." : error.getMessage());
        }
    }

    private void showPreviewError(String message) {
        Label label = new Label(message);
        label.setWrapText(true);
        label.getStyleClass().add("catalog-error");
        previewHolder.getChildren().setAll(label);
    }

    private static HBox seatingRow(String rowName) {
        Label label = Ui.muted(rowName);
        label.setAlignment(Pos.CENTER);
        fixedWidth(label, ROW_LABEL_WIDTH);
        HBox row = new HBox(AISLE_GAP, label);
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    private static void fixedWidth(Region region, double width) {
        region.setMinWidth(width);
        region.setPrefWidth(width);
        region.setMaxWidth(width);
    }

    private static TextField number(int value) {
        return CatalogController.input(Integer.toString(value), "0");
    }

    private static int inRange(TextField field, String label, int min, int max) {
        int number = integer(field, label);
        if (number < min || number > max) {
            throw new IllegalArgumentException(label + " must be between " + min + " and " + max + ".");
        }
        return number;
    }

    private static int integer(TextField field, String label) {
        try {
            return Integer.parseInt(field.getText().strip());
        } catch (NumberFormatException error) {
            throw new IllegalArgumentException(label + " must be a whole number.");
        }
    }
}
