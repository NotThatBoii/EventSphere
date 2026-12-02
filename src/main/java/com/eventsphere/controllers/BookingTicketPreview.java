package com.eventsphere.controllers;

import com.eventsphere.AppContext;
import com.eventsphere.models.Ticket;
import javafx.scene.Node;
import javafx.scene.SnapshotParameters;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.WritableImage;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.stage.FileChooser;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Locale;

import static com.eventsphere.controllers.BookingUi.*;

final class BookingTicketPreview {
    private final AppContext app;

    BookingTicketPreview(AppContext app) {
        this.app = app;
    }

    void show(Node owner, List<Ticket> tickets) {
        Dialog<Void> dialog = new Dialog<>();
        dialog.initOwner(owner.getScene().getWindow());
        dialog.setTitle("EventSphere · Ticket preview");
        Ui.styleDialog(dialog);
        dialog.getDialogPane().getStyleClass().add("ticket-dialog");
        dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);

        ComboBox<Ticket> choices = choices(ticket -> ticket.seatLabel() + " · " + ReservationController.categoryName(ticket.category()),
                "Choose a ticket");
        choices.getItems().setAll(tickets);
        VBox ticketCard = new VBox(14);
        ticketCard.getStyleClass().add("booking-ticket");
        Label notice = text("", "booking-notice");
        ReservationController.setNotice(notice, "", false);
        Button copy = action("Copy ticket ID", "button-secondary", () -> {
            ClipboardContent contents = new ClipboardContent();
            contents.putString(choices.getValue().id());
            if (Clipboard.getSystemClipboard().setContent(contents)) {
                ReservationController.setNotice(notice, "Ticket ID copied.", false);
            } else {
                ReservationController.setNotice(notice, "Could not copy the ID. Read it from the preview.", true);
            }
        });
        Button export = action("Export PNG", "button-primary", () -> export(ticketCard, choices.getValue(), notice));
        choices.setOnAction(event -> {
            render(ticketCard, choices.getValue());
            ReservationController.setNotice(notice, "", false);
        });
        choices.getSelectionModel().selectFirst();
        render(ticketCard, choices.getValue());

        VBox content = new VBox(12, field("Ticket", choices), ticketCard, row(8, copy, export), notice);
        content.setPrefWidth(530);
        dialog.getDialogPane().setContent(content);
        dialog.setResizable(true);
        dialog.showAndWait();
    }

    private static void render(VBox card, Ticket ticket) {
        Label brand = text("EventSphere", "ticket-brand");
        Label status = text(name(ticket.status()), "booking-badge");
        status.getStyleClass().add("booking-badge-" + ticket.status().name().toLowerCase(Locale.ROOT));
        HBox title = row(8, brand, spacer(), status);
        Label eventName = text(ticket.eventName(), "ticket-event-name");
        Label location = text(Ui.DATE_TIME.format(ticket.startsAt()) + "  ·  " + ticket.venueName(), "ticket-meta");
        GridPane information = new GridPane();
        information.getStyleClass().add("ticket-information");
        information.setHgap(22);
        information.setVgap(9);
        ColumnConstraints column = new ColumnConstraints();
        column.setHgrow(Priority.ALWAYS);
        information.getColumnConstraints().addAll(column, new ColumnConstraints(125));
        information.add(ticketField("Attendee", ticket.customerName()), 0, 0);
        information.add(ticketField("Seat", ticket.seatLabel()), 1, 0);
        information.add(ticketField("Category", ReservationController.categoryName(ticket.category())), 0, 1);
        information.add(ticketField("Price", Ui.money(ticket.priceCentavos())), 1, 1);

        VBox identifier = ticketField("Ticket ID", ticket.id());
        identifier.getStyleClass().add("ticket-identifier");
        card.getChildren().setAll(title, new VBox(4, eventName, location), information, identifier);
    }

    private static VBox ticketField(String label, String value) {
        return new VBox(3, text(label, "ticket-field-label"), text(value, "ticket-field-value"));
    }

    private void export(VBox ticketCard, Ticket ticket, Label notice) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Export ticket PNG");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("PNG image", "*.png"));
        chooser.setInitialFileName(ticket.id() + ".png");
        File destination = chooser.showSaveDialog(ticketCard.getScene().getWindow());
        if (destination == null) {
            return;
        }
        try {
            ticketCard.applyCss();
            ticketCard.layout();
            SnapshotParameters params = new SnapshotParameters();
            params.setFill(Color.TRANSPARENT);
            WritableImage snapshot = ticketCard.snapshot(params, null);
            int width = (int) snapshot.getWidth();
            int height = (int) snapshot.getHeight();
            int[] pixels = new int[width * height];
            snapshot.getPixelReader().getPixels(0, 0, width, height, PixelFormat.getIntArgbInstance(), pixels, 0, width);
            BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
            image.setRGB(0, 0, width, height, pixels, 0, width);
            if (!ImageIO.write(image, "PNG", destination)) {
                throw new IOException("PNG export is unavailable.");
            }
            ReservationController.setNotice(notice, "Saved " + destination.getName(), false);
        } catch (IOException | RuntimeException problem) {
            String message = "Could not export ticket. " + problem.getMessage();
            app.toast(message, true);
            ReservationController.setNotice(notice, message, true);
        }
    }
}
