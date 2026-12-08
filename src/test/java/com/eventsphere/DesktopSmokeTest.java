package com.eventsphere;

import com.eventsphere.models.Booking;
import com.eventsphere.models.CheckInResult;
import com.eventsphere.models.Ticket;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.DialogPane;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.WritableImage;
import javafx.stage.Stage;
import javafx.stage.Window;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import java.util.Locale;
import com.eventsphere.models.SeatingSection;
import com.eventsphere.models.Venue;
import java.time.LocalDateTime;
import java.util.EnumMap;
import com.eventsphere.models.TicketCategory;
import com.eventsphere.models.Event;
import com.eventsphere.models.EventStatus;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.control.ScrollPane;

@EnabledIfSystemProperty(named = "eventsphere.guiSmoke", matches = "true")
class DesktopSmokeTest {
    @TempDir Path storage;

    @BeforeAll
    static void startJavaFx() throws InterruptedException {
        CountDownLatch startup = new CountDownLatch(1);
        Platform.startup(() -> {
            Platform.setImplicitExit(false);
            startup.countDown();
        });
        assertTrue(startup.await(20, TimeUnit.SECONDS), "JavaFX did not start");
    }

    @AfterAll
    static void stopJavaFx() {
        Platform.exit();
    }

    @Test
    void rendersScreensAndCompletesReservationAndCheckIn() throws Exception {
        Path screenshots = Files.createDirectories(Path.of("target", "smoke"));
        Session session = onFx(() -> {
            Stage stage = new Stage();
            AppContext app = Main.launchWindow(stage, storage.resolve("smoke.db"));
            stage.setWidth(1366);
            stage.setHeight(768);
            return new Session(stage, app);
        });
        try {
            onFx(() -> {
                capture(session.stage().getScene(), screenshots.resolve("01-dashboard.png"));
                for (String screen : List.of("Events", "Venues", "Reports", "Settings")) {
                    nav(session.stage(), screen);
                    capture(session.stage().getScene(), screenshots.resolve(screen.toLowerCase(Locale.ROOT) + ".png"));
                }
                nav(session.stage(), "Reservations");
                button(session.root(), "Find adjacent seats").fire();
                assertEquals(2, session.root().lookupAll(".chart-seat.seat-selected").size(), "Recommendation did not highlight two seats");
                return null;
            });

            Ticket ticket = onFx(() -> reserveAndOpenTicket(session, screenshots));
            onFx(() -> {
                nav(session.stage(), "Check-In");
                field(session.root(), "check-in-ticket-id").setText(ticket.id());
                button(session.root(), "Validate ticket").fire();
                assertEquals("Valid ticket", ((Label) session.root().lookup(".checkin-result .section-title")).getText());
                button(session.root(), "Check in attendee").fire();
                assertEquals("Check-in complete", ((Label) session.root().lookup(".checkin-result .section-title")).getText());
                assertEquals(CheckInResult.Status.ALREADY_USED, session.app().ticketService().validate(0, ticket.id()).status());
                capture(session.stage().getScene(), screenshots.resolve("05-check-in.png"));
                button(session.root(), "Validate ticket").fire();
                assertTrue(button(session.root(), "Check in attendee").isDisabled(), "A used ticket can be checked in again");
                CatalogSmokeWorkflow.run(session.stage(), session.app());
                return null;
            });
        } finally {
            onFx(() -> {
                session.stage().close();
                return null;
            });
        }
    }

    @Test
    void navigatesTheLargestMapAtMinimumWindowSize() throws Exception {
        onFx(() -> {
            Stage stage = new Stage();
            try {
                AppContext app = Main.launchWindow(stage, storage.resolve("large-map.db"));
                var section = new SeatingSection(0, "Floor", 1, 40);
                var venue = app.venueService().save(new Venue(0,
                        "Large hall", "Cebu", 26, 40, List.of(section)));
                var start = LocalDateTime.now().plusDays(20);
                var rates = new EnumMap<TicketCategory, Long>(
                        TicketCategory.class);
                for (var category : TicketCategory.values()) rates.put(category, 10000L);
                var event = app.eventService().save(new Event(0, "Large show", "",
                        "Music", venue.id(), "", start, start.plusHours(2), EventStatus.ACTIVE, rates, 0));
                app.setSelectedEventId(event.id());
                stage.setWidth(920);
                stage.setHeight(630);
                nav(stage, "Reservations");
                var root = stage.getScene().getRoot();
                var nodes = root.lookupAll(".chart-seat");
                assertEquals(1040, nodes.size());
                Button first = (Button) nodes.stream().filter(Node::isFocusTraversable).findFirst().orElseThrow();
                first.requestFocus();
                for (var direction : List.of(KeyCode.RIGHT, KeyCode.DOWN)) {
                    int steps = direction == KeyCode.RIGHT ? 39 : 25;
                    for (int i = 0; i < steps; i++) {
                        stage.getScene().getFocusOwner().fireEvent(new KeyEvent(
                                KeyEvent.KEY_PRESSED, "", "", direction, false, false, false, false));
                    }
                }
                Button last = (Button) stage.getScene().getFocusOwner();
                assertTrue(last.getAccessibleText().startsWith("Z40"), last.getAccessibleText());
                var viewport = (ScrollPane) root.lookup("#reservation-seat-viewport");
                assertTrue(viewport.getHvalue() > .9, "Far-right seat did not scroll into view");
                assertTrue(viewport.getVvalue() > .9, "Last row did not scroll into view");
                last.fire();
                assertTrue(last.getAccessibleText().contains("selected"));
                assertEquals(1, nodes.stream().filter(Node::isFocusTraversable).count());
                assertFalse(button(root, "Confirm reservation").isDisabled());
            } finally {
                stage.close();
            }
            return null;
        });
    }

    private static Ticket reserveAndOpenTicket(Session session, Path screenshots) throws Exception {
        capture(session.stage().getScene(), screenshots.resolve("02-reservations.png"));
        field(session.root(), "reservation-customer-name").setText("Mika Santos");
        field(session.root(), "reservation-customer-email").setText("mika.santos@example.test");
        field(session.root(), "reservation-customer-phone").setText("09171234567");
        FutureTask<Void> confirmation = awaitDialog(pane -> ((Button) pane.lookupButton(ButtonType.OK)).fire());
        button(session.root(), "Confirm reservation").fire();
        confirmation.get(8, TimeUnit.SECONDS);
        Booking booking = session.app().bookingService().list().stream()
                .filter(item -> item.customerName().equals("Mika Santos")).findFirst().orElseThrow();
        assertEquals(2, booking.seatCount());
        assertEquals(0, session.root().lookupAll(".chart-seat.seat-selected").size(), "Selection remained after booking");
        List<Ticket> issued = session.app().ticketService().list(booking.id());
        assertEquals(2, issued.size());

        nav(session.stage(), "Bookings");
        capture(session.stage().getScene(), screenshots.resolve("03-bookings.png"));
        FutureTask<Void> preview = awaitDialog(pane -> {
            try {
                capture(pane.getScene(), screenshots.resolve("04-ticket.png"));
                Label event = (Label) pane.lookup(".ticket-event-name");
                assertEquals(booking.eventName(), event.getText());
            } finally {
                ((Button) pane.lookupButton(ButtonType.CLOSE)).fire();
            }
        });
        button(session.root(), "View tickets").fire();
        preview.get(8, TimeUnit.SECONDS);
        return issued.getFirst();
    }

    static void nav(Stage stage, String title) {
        stage.getScene().getRoot().lookupAll(".nav-button").stream().map(Button.class::cast)
                .filter(item -> title.equals(item.getAccessibleText())).findFirst().orElseThrow().fire();
        stage.getScene().getRoot().applyCss();
        stage.getScene().getRoot().layout();
        boolean unavailable = stage.getScene().getRoot().lookupAll(".label").stream().map(Label.class::cast)
                .anyMatch(label -> "Screen unavailable".equals(label.getText()));
        assertFalse(unavailable, title + " did not render");
    }

    static Button button(Parent root, String title) {
        return root.lookupAll(".button").stream().filter(Button.class::isInstance).map(Button.class::cast)
                .filter(item -> title.equals(item.getText())).findFirst().orElseThrow(() -> new AssertionError("Missing button " + title));
    }

    private static TextField field(Parent root, String id) {
        Node field = root.lookup("#" + id);
        assertNotNull(field, "Missing field " + id);
        return (TextField) field;
    }

    static FutureTask<Void> awaitDialog(DialogOperation operation) {
        FutureTask<Void> callback = new FutureTask<>(() -> {
            DialogPane pane = Window.getWindows().stream().filter(Window::isShowing).map(Window::getScene)
                    .map(Scene::getRoot).filter(DialogPane.class::isInstance).map(DialogPane.class::cast)
                    .findFirst().orElseThrow(() -> new AssertionError("Action did not open a dialog"));
            operation.run(pane);
            return null;
        });
        Platform.runLater(callback);
        return callback;
    }

    static void capture(Scene scene, Path path) throws Exception {
        scene.getRoot().applyCss();
        scene.getRoot().layout();
        WritableImage image = scene.snapshot(null);
        int width = (int) image.getWidth();
        int height = (int) image.getHeight();
        assertTrue(width > 200 && height > 200, "Rendered scene is unexpectedly small");
        int[] pixels = new int[width * height];
        image.getPixelReader().getPixels(0, 0, width, height, PixelFormat.getIntArgbInstance(), pixels, 0, width);
        BufferedImage bitmap = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        bitmap.setRGB(0, 0, width, height, pixels, 0, width);
        assertTrue(ImageIO.write(bitmap, "PNG", path.toFile()));
    }

    private static <T> T onFx(Callable<T> action) throws Exception {
        FutureTask<T> task = new FutureTask<>(action);
        Platform.runLater(task);
        try {
            return task.get(30, TimeUnit.SECONDS);
        } catch (ExecutionException failed) {
            if (failed.getCause() instanceof AssertionError assertion) {
                throw assertion;
            }
            if (failed.getCause() instanceof Exception problem) {
                throw problem;
            }
            throw failed;
        }
    }

    interface DialogOperation {
        void run(DialogPane pane) throws Exception;
    }

    private record Session(Stage stage, AppContext app) {
        Parent root() {
            return stage.getScene().getRoot();
        }
    }
}
