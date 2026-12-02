package com.eventsphere;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import com.eventsphere.models.Event;
import com.eventsphere.models.EventStatus;
import com.eventsphere.models.Venue;

import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DialogPane;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.stage.Stage;
import javafx.stage.Window;

/** Exercises organizer catalog actions on the JavaFX thread against the smoke-test database. */
final class CatalogSmokeWorkflow {
    private static final String VENUE_NAME = "Catalog Smoke Auditorium";
    private static final String EVENT_NAME = "Catalog Smoke Conference";
    private static final String EVENT_SEARCH = "Search by title, category, venue, or ID";
    private static final String VENUE_SEARCH = "Search by venue name or location";

    private CatalogSmokeWorkflow() {}

    static void run(Stage stage, AppContext app) {
        app.navigate("Venues");
        dialog(() -> button(stage.getScene().getRoot(), "New venue").fire(), pane -> {
            field(pane, "Venue name", TextField.class).setText(VENUE_NAME);
            field(pane, "Location", TextField.class).setText("Cebu City");
            field(pane, "Rows (3–26)", TextField.class).setText("4");
            field(pane, "Seats per row (3–40)", TextField.class).setText("16");
            button(pane, "Add section").fire();
            button(pane, "Save venue").fire();
        });
        Venue venue = app.venueService().list().stream().filter(item -> item.name().equals(VENUE_NAME)).findFirst().orElseThrow();
        assertEquals(64, venue.capacity());
        assertEquals(4, venue.sections().size());
        assertEquals(16, venue.sections().getLast().lastSeat());

        selectSearchResult(stage, VENUE_SEARCH, VENUE_NAME);
        dialog(() -> button(stage.getScene().getRoot(), "Edit").fire(), pane -> {
            field(pane, "Location", TextField.class).setText("Mandaue City");
            button(pane, "Save venue").fire();
        });
        assertEquals("Mandaue City", app.venueService().list().stream().filter(item -> item.id() == venue.id())
                .findFirst().orElseThrow().location());

        app.navigate("Events");
        dialog(() -> button(stage.getScene().getRoot(), "New event").fire(), pane -> {
            enterEvent(pane, EVENT_NAME, venue.id());
            button(pane, "Save event").fire();
        });
        Event event = app.eventService().list().stream().filter(item -> item.name().equals(EVENT_NAME)).findFirst().orElseThrow();
        assertEquals(64, event.capacity());
        assertEquals(EventStatus.ACTIVE, event.status());

        dialog(() -> button(stage.getScene().getRoot(), "New event").fire(), pane -> {
            enterEvent(pane, "Overlapping catalog smoke event", venue.id());
            button(pane, "Save event").fire();
            Label error = (Label) pane.lookup(".catalog-error");
            assertNotNull(error);
            assertTrue(error.isVisible());
            assertTrue(error.getText().contains("another event scheduled"), error.getText());
            ((Button) pane.lookupButton(ButtonType.CANCEL)).fire();
        });
        assertFalse(app.eventService().list().stream().anyMatch(item -> item.name().equals("Overlapping catalog smoke event")));

        selectSearchResult(stage, EVENT_SEARCH, EVENT_NAME);
        dialog(() -> button(stage.getScene().getRoot(), "Edit").fire(), pane -> {
            field(pane, "Category", TextField.class).setText("Research");
            button(pane, "Save event").fire();
        });
        assertEquals("Research", app.eventService().find(event.id()).orElseThrow().category());

        selectSearchResult(stage, EVENT_SEARCH, EVENT_NAME);
        confirm(() -> button(stage.getScene().getRoot(), "Cancel event").fire());
        assertEquals(EventStatus.CANCELLED, app.eventService().find(event.id()).orElseThrow().status());
        selectSearchResult(stage, EVENT_SEARCH, EVENT_NAME);
        assertTrue(button(stage.getScene().getRoot(), "Edit").isDisabled());
        confirm(() -> button(stage.getScene().getRoot(), "Delete").fire());
        assertTrue(app.eventService().find(event.id()).isEmpty());

        app.navigate("Venues");
        selectSearchResult(stage, VENUE_SEARCH, VENUE_NAME);
        confirm(() -> button(stage.getScene().getRoot(), "Delete").fire());
        assertFalse(app.venueService().list().stream().anyMatch(item -> item.id() == venue.id()));

        app.navigate("Settings");
        boolean compactBefore = app.compactSidebar();
        stage.getScene().getRoot().applyCss();
        stage.getScene().getRoot().layout();
        CheckBox compact = (CheckBox) stage.getScene().lookup(".check-box");
        assertNotNull(compact);
        compact.fire();
        assertEquals(!compactBefore, new AppContext(app.database()).compactSidebar());
        compact.fire();
        assertEquals(compactBefore, app.compactSidebar());
    }

    private static void enterEvent(DialogPane pane, String name, long venueId) {
        field(pane, "Event name", TextField.class).setText(name);
        field(pane, "Category", TextField.class).setText("Conference");
        ComboBox<?> selector = field(pane, "Venue", ComboBox.class);
        for (int index = 0; index < selector.getItems().size(); index++) {
            if (selector.getItems().get(index) instanceof Venue venue && venue.id() == venueId) {
                selector.getSelectionModel().select(index);
                return;
            }
        }
        throw new AssertionError("Catalog smoke venue is missing from the event form.");
    }

    private static <T extends Node> T field(Parent parent, String labelText, Class<T> type) {
        Node control = parent.lookupAll(".field-label").stream().filter(Label.class::isInstance).map(Label.class::cast)
                .filter(label -> labelText.equals(label.getText())).map(Label::getLabelFor).findFirst().orElseThrow();
        return type.cast(control);
    }

    private static void selectSearchResult(Stage stage, String searchPrompt, String term) {
        Parent root = stage.getScene().getRoot();
        root.applyCss();
        root.layout();
        TextField search = root.lookupAll(".text-field").stream().filter(TextField.class::isInstance).map(TextField.class::cast)
                .filter(field -> searchPrompt.equals(field.getPromptText())).findFirst().orElseThrow();
        search.setText(term);
        TableView<?> table = (TableView<?>) root.lookup(".table-view");
        assertNotNull(table);
        assertEquals(1, table.getItems().size());
        table.getSelectionModel().selectFirst();
    }

    private static Button button(Parent parent, String text) {
        parent.applyCss();
        parent.layout();
        return DesktopSmokeTest.button(parent, text);
    }

    private static void confirm(Runnable open) {
        dialog(open, pane -> {
            ButtonType confirm = pane.getButtonTypes().stream()
                    .filter(type -> type.getButtonData() == ButtonBar.ButtonData.OK_DONE).findFirst().orElseThrow();
            ((Button) pane.lookupButton(confirm)).fire();
        });
    }

    private static void dialog(Runnable open, Consumer<DialogPane> fill) {
        AtomicBoolean handled = new AtomicBoolean();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Platform.runLater(() -> {
            Window window = null;
            try {
                window = Window.getWindows().stream().filter(Window::isShowing)
                        .filter(item -> item.getScene() != null && item.getScene().getRoot() instanceof DialogPane)
                        .findFirst().orElseThrow(() -> new AssertionError("The catalog dialog did not open."));
                fill.accept((DialogPane) window.getScene().getRoot());
                assertFalse(window.isShowing(), "The catalog dialog stayed open after the action.");
                handled.set(true);
            } catch (Throwable error) {
                failure.set(error);
                if (window != null && window.isShowing()) {
                    window.hide();
                }
            }
        });
        open.run();
        if (failure.get() != null) {
            throw new AssertionError("Catalog dialog action failed.", failure.get());
        }
        assertTrue(handled.get(), "Catalog action did not enter the dialog loop.");
    }
}
